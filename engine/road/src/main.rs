//! The way between the phone and the computer, wherever the two are.
//!
//!   road open <key file> <port>   on the computer: whatever arrives is handed to 127.0.0.1:<port>
//!   road dial <id>                on the phone: a door on 127.0.0.1 that leads to the computer
//!
//! The two find each other by a public key. They talk directly whenever the networks allow it; when they do not, a relay
//! carries the bytes, encrypted. Who may use the computer is decided by Qiu itself, inside these bytes.
//! Lines on stdin: "net" the network changed, "again" the connection is stale. The program ends with the one that started it.
use iroh::{dns::DnsResolver, endpoint::{presets, Connection, RecvStream, SendStream}, Endpoint, EndpointId, SecretKey};
use std::{sync::{atomic::{AtomicUsize, Ordering::SeqCst}, Arc}, time::{Duration, Instant}};
use tokio::{io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader}, net::{TcpListener, TcpStream}, sync::Mutex, time::{sleep, timeout}};

const NAME: &[u8] = b"qiu/road/1";
type Any = Box<dyn std::error::Error + Send + Sync>;

fn say(s: impl std::fmt::Display) { use std::io::Write; let mut o = std::io::stdout().lock(); let _ = writeln!(o, "{s}"); let _ = o.flush(); }

/// Both directions, until either side is done with it.
async fn carry(tcp: TcpStream, mut send: SendStream, mut recv: RecvStream) -> Result<(), Any> {
    let _ = tcp.set_nodelay(true);
    let (mut r, mut w) = tcp.into_split();
    let up = async { let mut b = vec![0u8; 32768]; loop { let n = r.read(&mut b).await?; if n == 0 { break } send.write_all(&b[..n]).await?; } let _ = send.finish(); Ok::<_, Any>(()) };
    let down = async { let mut b = vec![0u8; 32768]; loop { match recv.read(&mut b).await? { Some(n) => w.write_all(&b[..n]).await?, None => break } } w.shutdown().await?; Ok::<_, Any>(()) };
    tokio::try_join!(up, down)?;
    Ok(())
}

/// Says which way the bytes take, each time that changes.
async fn way(c: Connection) {
    let mut last = String::new();
    while c.close_reason().is_none() {
        if let Some(p) = c.paths().iter().find(|p| p.is_selected()) { let now = if p.is_relay() { "relay" } else { "direct" }; if now != last { last = now.into(); say(format!("WAY {now} {}", p.rtt().as_millis())); } }
        sleep(Duration::from_millis(700)).await;
    }
}

async fn endpoint(key: SecretKey) -> Result<Endpoint, Any> {
    let mut b = Endpoint::builder(presets::N0).secret_key(key).alpns(vec![NAME.to_vec()]);
    if cfg!(target_os = "android") { // a program of its own cannot ask Android which name servers to use
        use iroh::dns::NameserverConfig as N;
        b = b.dns_resolver(DnsResolver::builder().add_nameserver_configs([N::udp("1.1.1.1".parse()?), N::udp("8.8.8.8".parse()?), N::https("1.1.1.1".parse()?)]).build());
    }
    Ok(b.bind().await?)
}

/// Waits for lines from the one that started this; leaves when it is gone.
fn listen(e: Endpoint, conn: Arc<Mutex<Option<Connection>>>) {
    tokio::spawn(async move {
        let mut l = BufReader::new(tokio::io::stdin()).lines();
        while let Ok(Some(s)) = l.next_line().await { match s.trim() { "net" => e.network_change().await, "again" => { if let Some(c) = conn.lock().await.take() { c.close(0u32.into(), b"again") } } _ => {} } }
        if let Some(c) = conn.lock().await.take() { c.close(0u32.into(), b"bye") }
        let _ = timeout(Duration::from_secs(2), e.close()).await; std::process::exit(0);
    });
}

async fn open(file: &str, port: u16) -> Result<(), Any> {
    let key = match std::fs::read(file) { Ok(b) if b.len() == 32 => SecretKey::from_bytes(&b.try_into().unwrap()), _ => { let k = SecretKey::generate(); std::fs::write(file, k.to_bytes())?; #[cfg(unix)] { use std::os::unix::fs::PermissionsExt; std::fs::set_permissions(file, std::fs::Permissions::from_mode(0o600))?; } k } };
    let e = endpoint(key).await?; say(format!("ID {}", e.id())); listen(e.clone(), Arc::new(Mutex::new(None)));
    let o = e.clone(); tokio::spawn(async move { o.online().await; say("ONLINE"); });
    let room = Arc::new(AtomicUsize::new(0));
    while let Some(i) = e.accept().await {
        if room.load(SeqCst) >= 24 { i.refuse(); continue } let room = room.clone(); room.fetch_add(1, SeqCst);
        tokio::spawn(async move {
            if let Ok(Ok(c)) = timeout(Duration::from_secs(12), async { i.await }).await {
                while let Ok((s, r)) = c.accept_bi().await { tokio::spawn(async move { if let Ok(t) = TcpStream::connect(("127.0.0.1", port)).await { let _ = carry(t, s, r).await; } }); }
            }
            room.fetch_sub(1, SeqCst);
        });
    }
    Ok(())
}

async fn dial(id: EndpointId) -> Result<(), Any> {
    let e = endpoint(SecretKey::generate()).await?; let conn: Arc<Mutex<Option<Connection>>> = Arc::new(Mutex::new(None)); listen(e.clone(), conn.clone());
    let d = TcpListener::bind(("127.0.0.1", 0)).await?; say(format!("PORT {}", d.local_addr()?.port()));
    let busy = Arc::new(AtomicUsize::new(0)); let mut idle = Instant::now();
    loop {
        let t = tokio::select! { r = d.accept() => r?.0, _ = sleep(Duration::from_secs(5)) => { // nobody asks: let the phone's radio sleep
            if busy.load(SeqCst) > 0 { idle = Instant::now() } if idle.elapsed() > Duration::from_secs(60) { if let Some(c) = conn.lock().await.take() { c.close(0u32.into(), b"idle") } }
            if idle.elapsed() > Duration::from_secs(300) { let _ = timeout(Duration::from_secs(2), e.close()).await; return Ok(()) } continue } };
        idle = Instant::now(); busy.fetch_add(1, SeqCst); let (e, conn, busy) = (e.clone(), conn.clone(), busy.clone());
        tokio::spawn(async move {
            for _ in 0..2 {
                let c = { let mut g = conn.lock().await; if g.as_ref().is_some_and(|c| c.close_reason().is_some()) { *g = None }
                    if g.is_none() { match timeout(Duration::from_secs(12), e.connect(id, NAME)).await { Ok(Ok(c)) => { tokio::spawn(way(c.clone())); *g = Some(c) } Ok(Err(x)) => { say(format!("LOST {x:#}").replace('\n', " ")); break } Err(_) => { say("LOST the computer does not answer"); break } } } g.clone().unwrap() };
                match timeout(Duration::from_secs(5), c.open_bi()).await { Ok(Ok((s, r))) => { let _ = carry(t, s, r).await; break } _ => { *conn.lock().await = None } }
            }
            busy.fetch_sub(1, SeqCst);
        });
    }
}

#[tokio::main(worker_threads = 2)]
async fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect(); let v: Vec<&str> = a.iter().map(String::as_str).collect();
    let r = match v.as_slice() { ["open", f, p] => match p.parse() { Ok(p) => open(f, p).await, Err(_) => Err("bad port".into()) }, ["dial", id] => match id.parse() { Ok(i) => dial(i).await, Err(_) => Err("bad id".into()) }, _ => Err("road open <key file> <port> | road dial <id>".into()) };
    if let Err(e) = r { say(format!("ERROR {e:#}").replace('\n', " ")); std::process::exit(1) }
}

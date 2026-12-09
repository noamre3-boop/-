import com.noam.gemma.Llama;
/** The app's own engine on a mid-size model with its own MTP layer (Ornith 1.5 9B, qwen35 + nextn) at the phone's 16K context, then the same prompt again with the model's built-in MTP layer. */
public class T14{
  static Llama.GenCallback cb(StringBuilder sb){return new Llama.GenCallback(){public boolean onToken(byte[] b){sb.append(new String(b));return true;}public void onPrefill(int d,int t){}};}
  static String tpl(String sys,String user){byte[][] r={"system".getBytes(),"user".getBytes()};byte[][] c={sys.getBytes(),user.getBytes()};return new String(Llama.applyTemplate(r,c,false));}
  static String rss(){StringBuilder sb=new StringBuilder();try{for(String l:java.nio.file.Files.readAllLines(java.nio.file.Paths.get("/proc/self/status")))if(l.startsWith("VmRSS")||l.startsWith("RssAnon")||l.startsWith("RssFile"))sb.append(l.replaceAll("\\s+"," ")).append(" ; ");}catch(Exception e){}return sb.toString();}
  static double msTok(String r){String[] x=r.split(",");return Double.parseDouble(x[3])/Math.max(1,Integer.parseInt(x[2]));}
  public static void main(String[] a){
    String ask="Write a JavaScript function drawGrid(ctx, w, h, size) that draws a grid of lines on a 2D canvas context. Only the code.";
    Llama.setShard(a.length>1?a[1]:""); Llama.wantMtp(false,3); Llama.selfMtp(false);
    long t=System.currentTimeMillis();
    System.out.println("load plain='"+Llama.load(a[0],4,4,16384,null)+"' secs="+(System.currentTimeMillis()-t)/1000);
    System.out.println("rss after load: "+rss());
    String p=tpl("You are a careful JavaScript programmer.",ask);
    System.out.println("tpl tail: "+p.substring(Math.max(0,p.length()-80)).replace("\n","\\n"));
    StringBuilder s0=new StringBuilder(),s1=new StringBuilder();
    String r0=Llama.generate(p.getBytes(),null,200,0f,0,cb(s0));
    System.out.println("plain "+r0+"  (prefill,ms,gen,ms,reused,drafted,accepted)");
    System.out.println("rss plain: "+rss());
    System.out.println("out0: "+s0.toString().replace("\n","\\n"));
    Llama.unload();
    Llama.setShard(a.length>1?a[1]:""); Llama.wantMtp(true,3); Llama.selfMtp(true);
    t=System.currentTimeMillis();
    System.out.println("load mtp='"+Llama.load(a[0],4,4,16384,null)+"' secs="+(System.currentTimeMillis()-t)/1000);
    System.out.println("mtp attach='"+Llama.loadMtp("")+"' has="+Llama.hasMtp());
    String r1=Llama.generate(p.getBytes(),null,200,0f,0,cb(s1));
    System.out.println("mtp "+r1+"  rss: "+rss());
    System.out.println("out1: "+s1.toString().replace("\n","\\n"));
    System.out.println("same output: "+s0.toString().equals(s1.toString())+String.format("  ms/token %.0f -> %.0f  speedup x%.2f",msTok(r0),msTok(r1),msTok(r0)/msTok(r1)));
    // runtime switch: draft length 1..3 and MTP off, without reloading (what the app's speed test does)
    for(int n=1;n<=3;n++){Llama.mtpUse(true,n);Llama.resetCache();StringBuilder sn=new StringBuilder();String rn=Llama.generate(p.getBytes(),null,200,0f,0,cb(sn));
      System.out.println("mtp n="+n+" "+rn+String.format("  ms/token %.0f  speedup x%.2f  same=%b",msTok(rn),msTok(r0)/msTok(rn),sn.toString().equals(s0.toString())));}
    Llama.mtpUse(false,0);Llama.resetCache();StringBuilder so=new StringBuilder();String ro=Llama.generate(p.getBytes(),null,200,0f,0,cb(so));
    System.out.println("mtp off at runtime "+ro+String.format("  ms/token %.0f  same=%b",msTok(ro),so.toString().equals(s0.toString())));
    // sampled (temp 0.7) with the Qwen4 defaults (presence 1.5) through the MTP path
    Llama.mtpUse(true,3);Llama.resetCache();StringBuilder st=new StringBuilder();String rt=Llama.generate(p.getBytes(),null,200,0.7f,0,cb(st));
    System.out.println("mtp temp0.7 "+rt+"  out: "+st.toString().replace("\n","\\n").substring(0,Math.min(300,st.length())));
    Llama.unload();}}

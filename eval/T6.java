import com.noam.gemma.Llama;
public class T6{
  static String tpl(boolean fast,String sys,String user){byte[][] r={"system".getBytes(),"user".getBytes()};byte[][] c={sys.getBytes(),user.getBytes()};return new String(fast?Llama.fastTemplate(r,c,false):Llama.applyTemplate(r,c,false));}
  static Llama.GenCallback cb(StringBuilder sb){return new Llama.GenCallback(){public boolean onToken(byte[] b){sb.append(new String(b));return true;}public void onPrefill(int d,int t){}};}
  public static void main(String[] a) throws Exception{
    System.out.println("main load='"+Llama.load(a[0],Integer.parseInt(a[2]),Integer.parseInt(a[2]),4096,null)+"' fast load='"+Llama.fastLoad(a[1],Integer.parseInt(a[3]),4096)+"' loaded="+Llama.fastLoaded());
    String pm=tpl(false,"You are main.","write a long story"), pf=tpl(true,"You are fast.","say hi");
    StringBuilder m1=new StringBuilder(),f1=new StringBuilder(),m2=new StringBuilder(),f2=new StringBuilder();
    String rm=Llama.generate(pm.getBytes(),null,60,0f,0,cb(m1)); String rf=Llama.fastGenerate(pf.getBytes(),60,0f,cb(f1));
    System.out.println("seq main "+rm+" fast "+rf);
    Llama.resetCache();
    // both at the same time
    final String[] r=new String[2];
    Thread t1=new Thread(()->{r[0]=Llama.generate(pm.getBytes(),null,60,0f,0,cb(m2));});
    Thread t2=new Thread(()->{r[1]=Llama.fastGenerate(pf.getBytes(),60,0f,cb(f2));});
    long s=System.nanoTime();t1.start();t2.start();t1.join();t2.join();
    System.out.println("par main "+r[0]+" fast "+r[1]+" in "+(System.nanoTime()-s)/1000000+"ms");
    System.out.println("main same: "+m1.toString().equals(m2.toString())+"  fast same(reused): "+f1.toString().equals(f2.toString()));
    // stop works
    StringBuilder f3=new StringBuilder();Thread t3=new Thread(()->Llama.fastGenerate(tpl(true,"x","count to 1000").getBytes(),100000,0.5f,cb(f3)));t3.start();Thread.sleep(150);Llama.fastStop();t3.join(3000);
    System.out.println("stopped: "+!t3.isAlive());
    Llama.fastUnload();System.out.println("unloaded fastLoaded="+Llama.fastLoaded());Llama.unload();}}

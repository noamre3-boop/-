import com.noam.gemma.Llama;
import java.nio.file.*;
/** Qwen4 35B-A3B (pruned mobile GGUF) on the app's own native engine: loads, answers sensibly, speed plain vs MTP, resident RAM */
public class T8{
  static float TEMP=0.7f;
  static String rss(){try{for(String l:Files.readAllLines(Paths.get("/proc/self/status")))if(l.startsWith("VmRSS"))return l.replaceAll("\\s+"," ");}catch(Exception e){}return "?";}
  static String tpl(String sys,String user){byte[][] r={"system".getBytes(),"user".getBytes()};byte[][] c={sys.getBytes(),user.getBytes()};return new String(Llama.applyTemplate(r,c,false));}
  static String gen(String p,int n,StringBuilder sb){return Llama.generate(p.getBytes(),null,n,TEMP,0,new Llama.GenCallback(){public boolean onToken(byte[] b){sb.append(new String(b));return true;}public void onPrefill(int d,int t){}});}
  static double tps(String r){String[] x=r.split(",");return Integer.parseInt(x[2])*1000.0/Math.max(1,Double.parseDouble(x[3]));}
  public static void main(String[] a){
    int th=Integer.parseInt(a.length>2?a[2]:"4");
    long t=System.currentTimeMillis();
    String le=Llama.load(a[0],th,th,8192,null);
    System.out.println("load='"+le+"' "+(System.currentTimeMillis()-t)+"ms rollback="+Llama.canRollback()+" "+rss());
    if(!le.isEmpty())return;
    String p=tpl("You are an expert JavaScript game programmer. Answer with code only.","Write a JavaScript function moveBall(ball, dt, W, H) that moves the ball by its velocity and bounces it off the walls.");
    StringBuilder s0=new StringBuilder();String r0=gen(p,200,s0);
    System.out.println("plain "+r0+" tok/s="+String.format("%.2f",tps(r0))+" "+rss());
    System.out.println("----- answer ("+s0.length()+" chars) -----\n"+s0+"\n------------------");
    StringBuilder he=new StringBuilder();gen(tpl("You are helpful.","ענה בעברית במשפט אחד: מה זה משחק פונג?"),60,he);
    System.out.println("hebrew: "+he.toString().replace("\n"," "));
    if(a.length>1&&!a[1].isEmpty()){
      Llama.unload();Llama.wantMtp(true,2);Llama.load(a[0],th,th,8192,null);
      System.out.println("mtp load='"+Llama.loadMtp(a[1])+"' has="+Llama.hasMtp()+" "+rss());
      StringBuilder s1=new StringBuilder();String r1=gen(p,200,s1);
      System.out.println("----- mtp answer -----\n"+s1+"\n------------------");
      System.out.println("mtp "+r1+" tok/s="+String.format("%.2f",tps(r1))+"  (prefill,ms,gen,ms,reused,drafted,accepted)");
      System.out.println("mtp same output: "+s0.toString().equals(s1.toString()));
    }
    Llama.unload();}}

import com.noam.gemma.Llama;
/** Fix round on the app's own engine: does the next prompt reuse the cache of the previous answer (thinking included)?
 *  Compares a plain user report with a <tool_response> report (Qwen templates keep the task's thinking for the latter). */
public class T13{
  static Llama.GenCallback cb(StringBuilder sb){return new Llama.GenCallback(){public boolean onToken(byte[] b){sb.append(new String(b));return true;}public void onPrefill(int d,int t){}};}
  static boolean TH=true;
  static String tpl(String[] r,String[] c){byte[][] R=new byte[r.length][],C=new byte[c.length][];for(int i=0;i<r.length;i++){R[i]=r[i].getBytes();C[i]=c[i].getBytes();}return new String(Llama.applyTemplate(R,C,TH));}
  public static void main(String[] a){
    System.out.println("load='"+Llama.load(a[0],4,4,4096,null)+"'");
    String sys="You are Gami Code, a coding agent on the user's phone. You build and fix small web games and apps in HTML, CSS and JavaScript. Keep answers short. When I report an error, fix the exact line that is wrong and explain the fix in one sentence. Never invent APIs that do not exist in the browser.",ask="What is 2+3? Answer with just the number.";
    for(String mode:new String[]{"plain","tool_response","nothink-plain","nothink-tool_response"}){
      TH=!mode.startsWith("nothink");
      Llama.resetCache();
      String p1=tpl(new String[]{"system","user"},new String[]{sys,ask});
      StringBuilder o=new StringBuilder();String r1=Llama.generate(p1.getBytes(),null,1500,0f,0,cb(o));
      String out=o.toString();String stored=(p1.endsWith("<think>\n")||p1.endsWith("<think>")?"<think>":"")+out;   // what the app keeps as the message
      String rep="[Run] Uncaught ReferenceError: x is not defined (line 3)";
      String p2=tpl(new String[]{"system","user","assistant","user"},new String[]{sys,ask,stored,mode.endsWith("plain")?rep:"<tool_response>\n"+rep+"\n</tool_response>"});
      StringBuilder o2=new StringBuilder();String r2=Llama.generate(p2.getBytes(),null,8,0f,0,cb(o2));
      String[] x=r1.split(","),y=r2.split(",");
      int gen1=Integer.parseInt(x[2]),pre1=Integer.parseInt(x[0])+Integer.parseInt(x[4]),pre2=Integer.parseInt(y[0]),reuse2=Integer.parseInt(y[4]);
      System.out.println(mode+": round1 prompt="+pre1+" gen="+gen1+" | round2 new prompt tokens="+pre2+" reused="+reuse2+" ("+(100*reuse2/Math.max(1,pre1+gen1))+"% of round 1) closedThink="+out.contains("</think>"));
    }
    Llama.unload();}}

import com.noam.gemma.Llama;
/** Earlier thinking of the same task is kept in the rendered prompt when asked (preserve_reasoning), and dropped otherwise. */
public class T11{
  static String tpl(String[] r,String[] c,boolean think){byte[][] R=new byte[r.length][],C=new byte[c.length][];for(int i=0;i<r.length;i++){R[i]=r[i].getBytes();C[i]=c[i].getBytes();}return new String(Llama.applyTemplate(R,C,think));}
  public static void main(String[] a){
    System.out.println("load='"+Llama.load(a[0],4,4,4096,null)+"'");
    String[] r={"system","user","assistant","user"};
    String[] c={"You build web games.","Build a snake game.","<think>\nPLAN-XYZ: canvas, grid, swipe.\n</think>\n\n<write path=\"index.html\">...</write>","[Run] Uncaught ReferenceError: foo is not defined"};
    Llama.setPreserveThinking(false);String off=tpl(r,c,true);
    Llama.setPreserveThinking(true);String on=tpl(r,c,true);
    System.out.println("preserve off keeps plan: "+off.contains("PLAN-XYZ"));
    System.out.println("preserve on keeps plan: "+on.contains("PLAN-XYZ"));
    int i=on.indexOf("PLAN-XYZ");System.out.println("on around: "+(i<0?"-":on.substring(Math.max(0,i-40),Math.min(on.length(),i+120)).replace("\n","\\n")));
    Llama.setPreserveThinking(false);Llama.unload();}}

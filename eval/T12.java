import com.noam.gemma.Llama;
/** Qwen-style templates keep the reasoning of assistant turns that come after the last real user message;
 *  test/tool reports sent as <tool_response> do not count as a new user message, so the task's thinking stays. */
public class T12{
  static String tpl(String[] r,String[] c,boolean think){byte[][] R=new byte[r.length][],C=new byte[c.length][];for(int i=0;i<r.length;i++){R[i]=r[i].getBytes();C[i]=c[i].getBytes();}return new String(Llama.applyTemplate(R,C,think));}
  public static void main(String[] a){
    System.out.println("load='"+Llama.load(a[0],4,4,4096,null)+"'");
    String[] r={"system","user","assistant","user"};
    String asst="<think>\nPLAN-XYZ: canvas, grid, swipe.\n</think>\n\n<write path=\"index.html\">...</write>";
    String plain=tpl(r,new String[]{"You build web games.","Build a snake game.",asst,"[Run] Uncaught ReferenceError: foo is not defined"},true);
    String wrapped=tpl(r,new String[]{"You build web games.","Build a snake game.",asst,"<tool_response>\n[Run] Uncaught ReferenceError: foo is not defined\n</tool_response>"},true);
    System.out.println("plain report keeps plan: "+plain.contains("PLAN-XYZ"));
    System.out.println("tool_response report keeps plan: "+wrapped.contains("PLAN-XYZ"));
    int i=wrapped.indexOf("<|im_start|>assistant");System.out.println("wrapped tail: "+(i<0?"-":wrapped.substring(i).replace("\n","\\n")));
    Llama.unload();}}

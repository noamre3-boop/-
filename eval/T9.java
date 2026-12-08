import com.noam.gemma.Llama;
/** grammar-constrained output + persisted system-prompt snapshots (instant first answer after reload) */
public class T9{
  static String tpl(String sys,String user){byte[][] r={"system".getBytes(),"user".getBytes()};byte[][] c={sys.getBytes(),user.getBytes()};return new String(Llama.applyTemplate(r,c,false));}
  static String gen(String p,int n,StringBuilder sb){return Llama.generate(p.getBytes(),null,n,0f,0,new Llama.GenCallback(){public boolean onToken(byte[] b){sb.append(new String(b));return true;}public void onPrefill(int d,int t){}});}
  public static void main(String[] a){
    System.out.println("load='"+Llama.load(a[0],4,4,8192,null)+"' rollback="+Llama.canRollback());
    String g="root ::= \"{\\\"game\\\":\\\"\" [a-z]{2,12} \"\\\",\\\"lives\\\":\" [1-9] \"}\"";
    Llama.setGrammar(g);StringBuilder o=new StringBuilder();
    gen(tpl("You answer in JSON.","Describe a snake game as JSON with its name and number of lives.")+"<think>\n\n</think>\n\n",60,o);
    Llama.setGrammar("");
    System.out.println("grammar out="+o+"  valid="+o.toString().matches("\\{\"game\":\"[a-z]{2,12}\",\"lives\":[1-9]\\}"));
    StringBuilder sys=new StringBuilder("You are Gami, a game builder on a phone. ");
    for(int i=0;i<12;i++)sys.append("Rule "+i+": write complete, working code with clear names and no placeholders. ");
    String p=tpl(sys.toString(),"Say hi in three words.")+"<think>\n\n</think>\n\n";
    StringBuilder x=new StringBuilder();String r1=gen(p,12,x);
    String ck=System.getProperty("java.io.tmpdir")+"/gami_t9.ckpt";new java.io.File(ck).delete();
    boolean saved=Llama.saveCkpts(ck);
    Llama.unload();Llama.load(a[0],4,4,8192,null);
    int n=Llama.loadCkpts(ck);
    String p2=tpl(sys.toString(),"Name one fruit.")+"<think>\n\n</think>\n\n";
    StringBuilder y=new StringBuilder();String r2=gen(p2,12,y);
    System.out.println("first "+r1+"  saved="+saved+" restored="+n+"  after reload "+r2+"  (prefill,ms,gen,ms,reused,...)");
    System.out.println("ckpt reuse after reload: "+(n>0&&Integer.parseInt(r2.split(",")[4])>60)+"  answer="+y.toString().trim());
    Llama.unload();}}

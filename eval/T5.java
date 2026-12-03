import com.noam.gemma.Llama;
public class T5{
  static String gen(String p,StringBuilder sb){return Llama.generate(p.getBytes(),null,24,0f,0,new Llama.GenCallback(){public boolean onToken(byte[] b){sb.append(new String(b));return true;}public void onPrefill(int d,int t){}});}
  static String tpl(String sys,String user){byte[][] r={"system".getBytes(),"user".getBytes()};byte[][] c={sys.getBytes(),user.getBytes()};return new String(Llama.applyTemplate(r,c,false));}
  public static void main(String[] a){
    String sys="You are a helpful assistant. ".repeat(30);
    System.out.println("load='"+Llama.load(a[0],2,2,4096,null)+"' rollback="+Llama.canRollback());
    String pa=tpl(sys,"first question about apples"),pb=tpl(sys,"second question about pears and more");
    System.out.println("tpl: "+pa.substring(0,Math.min(60,pa.length())).replace("\n","\\n")+" ... len "+pa.length());
    StringBuilder a1=new StringBuilder(),b1=new StringBuilder(),b2=new StringBuilder(),a2=new StringBuilder();
    System.out.println("A  "+gen(pa,a1));
    System.out.println("B  "+gen(pb,b1)+"  (reused should be ~system length)");
    System.out.println("A' "+gen(pa,a2)+"  (restored again)");
    Llama.unload();Llama.load(a[0],2,2,4096,null);
    System.out.println("Bf "+gen(pb,b2)+" (fresh)");
    System.out.println("B same as fresh: "+b1.toString().equals(b2.toString())+"  A same: "+a1.toString().equals(a2.toString()));
    System.out.println("b1="+b1.toString().replace("\n"," ").substring(0,Math.min(60,b1.length())));
    Llama.unload();}}

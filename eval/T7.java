import com.noam.gemma.Llama;
public class T7{
  static String gen(String p,int draft,int n,StringBuilder sb){return Llama.generate(p.getBytes(),null,n,0f,draft,new Llama.GenCallback(){public boolean onToken(byte[] b){sb.append(new String(b));return true;}public void onPrefill(int d,int t){}});}
  static String tpl(String sys,String user){byte[][] r={"system".getBytes(),"user".getBytes()};byte[][] c={sys.getBytes(),user.getBytes()};return new String(Llama.applyTemplate(r,c,false));}
  public static void main(String[] a){
    System.out.println("load='"+Llama.load(a[0],4,4,8192,null)+"' rollback="+Llama.canRollback());
    String code="function update(dt){\n  for (const e of enemies) {\n    e.x += e.vx * dt;\n    e.y += e.vy * dt;\n    if (e.x < 0 || e.x > W) e.vx = -e.vx;\n    if (e.y < 0 || e.y > H) e.vy = -e.vy;\n  }\n  player.x = Math.max(0, Math.min(W, player.x));\n  score += dt;\n}\n";
    String p=tpl("You copy code exactly.","Repeat this code exactly, character for character, then stop:\n"+code)+"<think>\n\n</think>\n\n";
    StringBuilder s0=new StringBuilder(),s1=new StringBuilder();
    String r0=gen(p,0,160,s0); Llama.unload(); Llama.load(a[0],4,4,8192,null);
    String r1=gen(p,10,160,s1);
    System.out.println("spec0 "+r0); System.out.println("spec10 "+r1+"  (prefill,ms,gen,ms,reused,drafted,accepted)");
    String[] x=r0.split(","),y=r1.split(",");
    double t0=Double.parseDouble(x[3])/Math.max(1,Integer.parseInt(x[2])),t1=Double.parseDouble(y[3])/Math.max(1,Integer.parseInt(y[2]));
    System.out.println("same output: "+s0.toString().equals(s1.toString())+"  ms/token "+String.format("%.1f -> %.1f  speedup x%.2f",t0,t1,t0/t1));
    StringBuilder ru=new StringBuilder();
    gen(tpl("You are helpful.","Ответь по-русски, одним предложением: как дела?")+"<think>\n\n</think>\n\n",0,40,ru);
    boolean cyr=ru.toString().codePoints().anyMatch(c->c>=0x400&&c<=0x4FF);
    System.out.println("lang guard: cyrillic in output="+cyr+"  out="+ru.toString().replace("\n"," "));
    Llama.unload();}}

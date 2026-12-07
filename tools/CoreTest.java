import org.aimos.haomamos.*;
import java.util.*;
public class CoreTest {
  static void ok(boolean b){if(!b)throw new AssertionError("test failed");}
  public static void main(String[] args){
    EventCorrelator c=new EventCorrelator();
    ok(c.onPrompt("前方有桌",1000)==null);
    ok(c.begin("manual",2000));
    ok(!c.begin("auto",2200));
    EventCorrelator.Event e=c.onPrompt("前方有桌子",2712);
    ok(e!=null && e.durationMs()==712 && !e.missed);
    ok(!c.begin("auto",2800));
    ok(c.begin("auto",4000));
    ok(c.tick(12001)!=null);
    PromptFilter p=new PromptFilter();
    ok(PromptFilter.isGuidance("前方有黑色椅子"));
    ok(!PromptFilter.isGuidance("AI MOS"));
    ok(p.ingest(Arrays.asList("前方有黑色椅子"),1000).isEmpty());
    ok(p.ingest(Arrays.asList("前方有黑色椅子","左侧有桌子需要绕行"),1500).size()==1);
    ObjectTrigger t=new ObjectTrigger();
    t.observe(Arrays.asList(1),1000);t.observe(Arrays.asList(1),2000);
    t.observe(Arrays.asList(1),3000);t.observe(Arrays.asList(1),4000);
    ok(t.observe(Arrays.asList(1,2),5100)==-1);
    ok(t.observe(Arrays.asList(1,2),5600)==5100);
    System.out.println("Core tests passed");
  }
}

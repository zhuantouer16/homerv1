import org.aimos.haomamos.MosScorer;
import java.util.Locale;

public final class MosScorerTest {
    private static void ok(boolean test,String msg){if(!test)throw new AssertionError(msg);}
    private static void near(double actual,double expected){ok(Math.abs(actual-expected)<1e-9,"expected "+expected+" got "+actual);}
    public static void main(String[] args){
        near(MosScorer.latencyScore(0),5); near(MosScorer.latencyScore(400),5);
        near(MosScorer.latencyScore(1000),4);near(MosScorer.latencyScore(1800),3);
        near(MosScorer.latencyScore(3000),2);near(MosScorer.latencyScore(5000),1);
        near(MosScorer.latencyScore(10000),1);
        double previous=5;
        for(int i=100;i<=8000;i++) {double score=MosScorer.latencyScore(i);
            ok(score<=previous && score>=1 && score<=5,"not monotonic at "+i); previous=score;}
        MosScorer m=new MosScorer();
        ok(!m.snapshot(0).available,"empty must have no MOS");
        ok(!m.add(99,false,1000),"invalid tiny interval");
        ok(!m.add(8001,false,1000),"invalid interval beyond timeout");
        ok(!m.snapshot(1000).available,"invalid events cannot score");
        ok(m.add(1000,false,1200),"first sample accepted");
        MosScorer.Snapshot s=m.snapshot(1200);
        ok(s.available && s.sampleCount==1 && s.lowConfidence(),"early display sample warning");
        near(s.value,4);
        // Score stays unchanged in event-free time: no random refreshes.
        near(m.snapshot(121000).value,4);
        m.add(400,false,122000);m.add(1800,true,123000);
        s=m.snapshot(123001);ok(s.sampleCount==3 && s.manualCount==1 && s.automaticCount==2,"mixed sources");
        ok(s.medianMs==1000 && s.p90Ms==1800,"median/P90 wrong");
        near(s.value,0.7*4+0.3*3);
        for(int i=0;i<23;i++)m.add(700,false,124000+i*100);
        ok(m.snapshot(126400).sampleCount==20,"ring bound");
        ok(!m.snapshot(126400+MosScorer.WINDOW_MS+1).available,"stale results must disappear");
        m.add(700,false,800000);m.reset();ok(!m.snapshot(800001).available,"reset");
        System.out.println("MOS scoring tests passed: latency mapping, window, P90, expiry, sample count, reset");
    }
}

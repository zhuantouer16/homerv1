package org.aimos.haomamos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Experimental, latency-only experience proxy, NOT a validated subjective AI MOS.
 * Accepts only measured, temporally paired candidate events. Unpaired OCR changes,
 * timeouts and track churn are never fabricated into scores. All times monotonic ms.
 *
 * Curve is an explicitly defined provisional mapping, not a validated MOS standard:
 * 400ms -> 5.0; 1000ms -> 4.0; 1800ms -> 3.0; 3000ms -> 2.0; 5000ms -> 1.0.
 * 0.7 * mapped median + 0.3 * mapped P90, over <=20 events within 10 minutes.
 */
public final class MosScorer {
    public static final int MAX_SAMPLES = 20;
    public static final long WINDOW_MS = 10 * 60 * 1000L;
    public static final long MIN_LATENCY_MS = 100L;
    public static final long MAX_LATENCY_MS = EventCorrelator.TIMEOUT_MS;
    public static final String MODEL_ID = "experimental_latency_v1";

    private static final class Sample {
        final long timeMs, latencyMs;
        final boolean manual;
        Sample(long timeMs, long latencyMs, boolean manual) {
            this.timeMs=timeMs; this.latencyMs=latencyMs; this.manual=manual;
        }
    }

    public static final class Snapshot {
        public final boolean available;
        public final double value;
        public final int sampleCount, automaticCount, manualCount;
        public final long latestLatencyMs, latestTimeMs, medianMs, p90Ms;
        Snapshot(boolean available,double value,int n,int auto,int manual,
                 long latency,long time,long median,long p90){
            this.available=available;this.value=value;this.sampleCount=n;
            this.automaticCount=auto;this.manualCount=manual;
            this.latestLatencyMs=latency;this.latestTimeMs=time;
            this.medianMs=median;this.p90Ms=p90;
        }
        public boolean lowConfidence(){return available && sampleCount<5;}
    }

    private final List<Sample> samples = new ArrayList<>();

    /** Return false for impossible/unresolved candidate response intervals. */
    public synchronized boolean add(long latencyMs, boolean manual, long measurementTimeMs) {
        if(latencyMs<MIN_LATENCY_MS || latencyMs>MAX_LATENCY_MS) return false;
        expire(measurementTimeMs);
        samples.add(new Sample(measurementTimeMs, latencyMs, manual));
        while(samples.size()>MAX_SAMPLES)samples.remove(0);
        return true;
    }

    public synchronized void reset(){samples.clear();}

    private void expire(long nowMs){
        for(Iterator<Sample> it=samples.iterator();it.hasNext();) {
            Sample s=it.next();
            if(s.timeMs>nowMs || nowMs-s.timeMs>WINDOW_MS) it.remove();
        }
    }

    public synchronized Snapshot snapshot(long nowMs){
        expire(nowMs);
        int n=samples.size();
        if(n==0)return new Snapshot(false,Double.NaN,0,0,0,-1,-1,-1,-1);
        List<Long> times=new ArrayList<>(n);
        int manual=0;
        for(Sample s:samples){times.add(s.latencyMs);if(s.manual)manual++;}
        Collections.sort(times);
        long median;
        if(n%2==1)median=times.get(n/2);
        else median=(times.get(n/2-1)+times.get(n/2))/2;
        long p90=times.get(Math.max(0,(int)Math.ceil(n*0.9)-1));
        double estimate=0.7*latencyScore(median)+0.3*latencyScore(p90);
        estimate=Math.max(1,Math.min(5,estimate));
        Sample last=samples.get(n-1);
        return new Snapshot(true,estimate,n,n-manual,manual,last.latencyMs,
                            last.timeMs,median,p90);
    }

    /** Monotone non-increasing, continuous 1..5 mapping. */
    public static double latencyScore(long ms){
        if(ms<=400) return 5;
        if(ms<=1000) return 5-(ms-400)/600.0;
        if(ms<=1800) return 4-(ms-1000)/800.0;
        if(ms<=3000) return 3-(ms-1800)/1200.0;
        if(ms<=5000) return 2-(ms-3000)/2000.0;
        return 1;
    }
}

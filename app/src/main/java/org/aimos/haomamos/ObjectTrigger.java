package org.aimos.haomamos;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.List;

/** Detect newly stable tracking IDs, not generic frame-to-frame OCR intervals. */
public final class ObjectTrigger {
    private static final class Track {
        long first, last; int count; boolean emitted;
        Track(long t) { first=t;last=t;count=1; }
    }
    private final Map<Integer,Track> tracks=new HashMap<>();
    private long initialized=-1;
    private long lastTriggered=-100_000;
    private int sampledFrames=0;
    public void reset(){tracks.clear();initialized=-1;lastTriggered=-100_000;sampledFrames=0;}

    /** Returns earliest sample for a new track or -1; detector's ID may churn on camera motion. */
    public long observe(List<Integer> ids,long frameTimeMs){
        if(initialized<0) initialized=frameTimeMs;
        sampledFrames++;
        Set<Integer> visible=new HashSet<>(ids);
        for (Iterator<Map.Entry<Integer,Track>> it=tracks.entrySet().iterator();it.hasNext();) {
            Track t=it.next().getValue();if(frameTimeMs-t.last>1800) it.remove();
        }
        long candidate=-1;
        for(Integer id:visible){
            if(id==null) continue;
            Track t=tracks.get(id);
            if(t==null){t=new Track(frameTimeMs);tracks.put(id,t);} else {t.count++;t.last=frameTimeMs;}
            // The first ~4s / 5 frames establish a baseline; existing objects do not trigger.
            if(!t.emitted && t.count>=2 && t.first-initialized>=4000 && sampledFrames>=5
                   && frameTimeMs-lastTriggered>=2500){
                t.emitted=true;lastTriggered=frameTimeMs;
                if(candidate<0 || t.first<candidate) candidate=t.first;
            }
        }
        return candidate;
    }
}

package org.aimos.haomamos;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.ArrayList;

/** OCR screen events can only weakly correlate to objects; do not treat them as ground truth. */
public final class PromptFilter {
    private static final String[] WORDS={"前方","左侧","右侧","障碍","椅","桌","行人","车辆","台阶","楼梯","停下","可通行","绕行","红绿灯","注意","道路","小心","路口","斑马线"};
    private Set<String> previous=new HashSet<>();
    private boolean primed=false;
    private long lastBlank=-1;

    public static String clean(String text){
        if(text==null)return "";
        return text.replaceAll("[\\s\\p{Punct}，。！？、：；（）【】]+","").trim();
    }
    public static boolean isGuidance(String text){
        String t=clean(text);
        if(t.length()<5 || t.length()>110)return false;
        for(String x:WORDS)if(t.contains(x))return true;
        return false;
    }
    public synchronized List<String> ingest(List<String> lines,long timestampMs){
        Set<String> current=new HashSet<>();
        for(String line:lines){String c=clean(line);if(isGuidance(c))current.add(c);}
        List<String> updates=new ArrayList<>();
        if(primed){for(String s:current)if(!previous.contains(s))updates.add(s);}
        // OCR intermittent misses do not necessarily mean old text disappeared.
        if(!current.isEmpty()){
            previous=current;lastBlank=-1;
        } else if(lastBlank<0) lastBlank=timestampMs;
        else if(timestampMs-lastBlank>2500)previous.clear();
        primed=true;
        return updates;
    }
    public synchronized void reset(){previous.clear();primed=false;lastBlank=-1;}
}

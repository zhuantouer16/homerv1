package org.aimos.haomamos;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Weak visual scene-change trigger for stationary, controlled tests.
 * Samples camera-preview region ABOVE the OCR text region. Not a semantic
 * object detector; scene motion/lighting can cause false candidates.
 */
public final class SceneChangeTrigger {
    private static final int GRID_X=20, GRID_Y=12;
    private static final int CELLS=GRID_X*GRID_Y;
    private final int[] last=new int[CELLS];
    private boolean primed=false;
    private long beginMs=-1, lastTriggerMs=-100000L;
    private int stableFrames=0;
    private double lastMean=0;

    public void reset(){primed=false;beginMs=-1;lastTriggerMs=-100000L;stableFrames=0;lastMean=0;}

    public boolean isReady(){return primed && stableFrames>=2;}

    /**
     * @return screenshot sample time of first significant visual change, or -1.
     * A trigger is allowed only after the preview has settled for several frames.
     */
    public long observe(Bitmap bmp,long nowMs){
        if(bmp==null || bmp.isRecycled() || bmp.getWidth()<8 || bmp.getHeight()<8)return -1;
        int[] curr=new int[CELLS];
        int i=0;
        for(int y=0;y<GRID_Y;y++){
            int py=Math.min(bmp.getHeight()-1,(int)((y+0.5)*bmp.getHeight()/GRID_Y));
            for(int x=0;x<GRID_X;x++){
                int px=Math.min(bmp.getWidth()-1,(int)((x+0.5)*bmp.getWidth()/GRID_X));
                int rgb=bmp.getPixel(px,py);
                curr[i++]=(Color.red(rgb)*30+Color.green(rgb)*59+Color.blue(rgb)*11)/100;
            }
        }
        if(!primed){
            System.arraycopy(curr,0,last,0,CELLS);
            primed=true;beginMs=nowMs;return -1;
        }
        int sum=0,distinct=0;
        for(i=0;i<CELLS;i++){
            int d=Math.abs(curr[i]-last[i]);
            sum+=d;if(d>29)distinct++;
        }
        System.arraycopy(curr,0,last,0,CELLS);
        lastMean=sum/(double)CELLS;
        final boolean stable=lastMean<9.5 && distinct<12;
        final boolean changed=lastMean>19 && distinct>=45;
        long candidate=-1;
        if(changed && stableFrames>=2 && nowMs-beginMs>1800 && nowMs-lastTriggerMs>=2500){
            candidate=nowMs;
            lastTriggerMs=nowMs;
        }
        if(stable)stableFrames=Math.min(20,stableFrames+1);
        else stableFrames=0;
        return candidate;
    }

    public double getLastMean(){return lastMean;}
}

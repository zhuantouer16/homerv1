package org.aimos.haomamos;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

public final class ChartView extends View {
    private final List<Long> points=new ArrayList<>();
    private final Paint p=new Paint(3);
    private static final int AMBER=Color.rgb(255,192,65);
    public ChartView(Context c){super(c);}
    public void add(long millis){points.add(millis);if(points.size()>18)points.remove(0);invalidate();}
    private void paint(int color,float thickness){p.setColor(color);p.setStrokeWidth(thickness);p.setStyle(Paint.Style.STROKE);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);
        float w=getWidth(),h=getHeight(),left=38,right=w-8,top=8,bottom=h-24;
        paint(0xff64748b,1f);
        for(int j=0;j<4;j++){float y=top+(bottom-top)*j/3f;c.drawLine(left,y,right,y,p);}
        p.setStyle(Paint.Style.FILL);p.setTextSize(21);
        long min=0,max=2500;
        if(points.size()>=2){
            long lo=Long.MAX_VALUE,hi=0;
            for(long v:points){lo=Math.min(lo,v);hi=Math.max(hi,v);}
            min=Math.max(0,(long)(lo-0.25*Math.max(150,hi-lo)));
            max=Math.max(min+250,(long)(hi+0.25*Math.max(150,hi-lo)));
        }
        p.setColor(0xffd1d5db);p.setTextSize(23);
        for(int j=0;j<4;j++){String y=""+(max-(max-min)*j/3);c.drawText(y,0,top+(bottom-top)*j/3f+8,p);}
        p.setTextSize(19);p.setColor(0xff94a3b8);c.drawText("最近 "+points.size()+" 次事件 (ms)",left,bottom+20,p);
        if(points.size()==0){p.setColor(0xffaab4c3);p.setTextSize(27);c.drawText("等待有效事件…",left+15,(top+bottom)/2,p);return;}
        if(points.size()==1){float y=bottom-(bottom-top)*(points.get(0)-min)/(float)(max-min);p.setStyle(Paint.Style.FILL);p.setColor(AMBER);c.drawCircle(left,y,6,p);return;}
        paint(AMBER,5f);
        for(int j=1;j<points.size();j++){
            float x1=left+(right-left)*(j-1)/(points.size()-1f),x2=left+(right-left)*j/(points.size()-1f);
            float y1=bottom-(bottom-top)*(points.get(j-1)-min)/(float)(max-min),y2=bottom-(bottom-top)*(points.get(j)-min)/(float)(max-min);
            c.drawLine(x1,y1,x2,y2,p);
        }
        p.setStyle(Paint.Style.FILL);for(int j=0;j<points.size();j++){
            float x=left+(right-left)*j/(points.size()-1f),y=bottom-(bottom-top)*(points.get(j)-min)/(float)(max-min);
            c.drawCircle(x,y,4,p);
        }
    }
}

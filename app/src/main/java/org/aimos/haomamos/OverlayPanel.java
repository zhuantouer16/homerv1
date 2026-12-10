package org.aimos.haomamos;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Overlay is FLAG_SECURE to avoid including itself in on-device screen OCR. */
public final class OverlayPanel {
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private final LinearLayout frame,details;
    private final TextView latency,mos,status,prompt,scoreInfo,miniMos,diagnostics;
    private final ChartView chart;
    private final Context context;
    private boolean attached=false;
    private int lastX,lastY; private float rawX,rawY;

    public OverlayPanel(Context c,Runnable manual,Runnable stop){
        context=c;
        wm=(WindowManager)c.getSystemService(Context.WINDOW_SERVICE);
        lp=new WindowManager.LayoutParams(dp(306),WindowManager.LayoutParams.WRAP_CONTENT,
            Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|
            WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.START;lp.x=dp(12);lp.y=dp(66);
        frame=new LinearLayout(c);frame.setOrientation(LinearLayout.VERTICAL);frame.setPadding(dp(10),dp(7),dp(10),dp(9));
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xe3141d2b);bg.setCornerRadius(dp(14));frame.setBackground(bg);
        details=new LinearLayout(c);details.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(c);header.setGravity(Gravity.CENTER_VERTICAL);frame.addView(header);
        TextView drag=txt("≡  AI MOS · 实验",14,0xffd2def4);drag.setTypeface(null,Typeface.BOLD);
        header.addView(drag,new LinearLayout.LayoutParams(0,dp(34),1));
        miniMos=txt("--",16,0xffff7587);miniMos.setTypeface(null,Typeface.BOLD);header.addView(miniMos);
        Button fold=btn("收起");header.addView(fold);fold.setOnClickListener(v->{
            details.setVisibility(details.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);
            fold.setText(details.getVisibility()==View.VISIBLE?"收起":"展开");
        });
        drag.setOnTouchListener((v,event)->{
            switch(event.getAction()){
                case MotionEvent.ACTION_DOWN: rawX=event.getRawX();rawY=event.getRawY();lastX=lp.x;lastY=lp.y;return true;
                case MotionEvent.ACTION_MOVE: lp.x=Math.max(0,lastX+(int)(event.getRawX()-rawX));
                    lp.y=Math.max(0,lastY+(int)(event.getRawY()-rawY));
                    if(attached)wm.updateViewLayout(frame,lp);return true;
                case MotionEvent.ACTION_UP:return true;
            }return false;
        });
        frame.addView(details);
        LinearLayout valueRow=new LinearLayout(c);valueRow.setGravity(Gravity.CENTER_VERTICAL);details.addView(valueRow);
        TextView delayLabel=txt("最近候选响应时延",13,0xff94b8eb);
        valueRow.addView(delayLabel,new LinearLayout.LayoutParams(0,dp(38),1));
        latency=txt("-- ms",22,0xffffc045);latency.setTypeface(null,Typeface.BOLD);valueRow.addView(latency);
        chart=new ChartView(c);details.addView(chart,new LinearLayout.LayoutParams(-1,dp(124)));
        LinearLayout mosRow=new LinearLayout(c);mosRow.setGravity(Gravity.CENTER_VERTICAL);details.addView(mosRow);
        TextView mosLabel=txt("AI MOS*",19,0xffff7587);mosRow.addView(mosLabel,new LinearLayout.LayoutParams(0,dp(42),1));
        mos=txt("--",27,0xffff7587);mos.setTypeface(null,Typeface.BOLD);mosRow.addView(mos);
        scoreInfo=txt("等待有效测量事件 · MOS 暂不可用",12,0xffbed1df);details.addView(scoreInfo);
        status=txt("等待开启采集",12,0xffd5e0f4);details.addView(status);
        diagnostics=txt("采集帧 0 | OCR提示 0 | 自动起点 0 | 有效配对 0",11,0xff80d7cc);details.addView(diagnostics);
        prompt=txt("尚无文字提示",12,0xffabb6c8);details.addView(prompt);
        LinearLayout buttons=new LinearLayout(c);details.addView(buttons);
        Button mark=btn("标记目标出现");buttons.addView(mark,new LinearLayout.LayoutParams(0,dp(40),1));
        mark.setOnClickListener(v->manual.run());
        Button close=btn("停止");buttons.addView(close);close.setOnClickListener(v->stop.run());
        TextView foot=txt("* 仅基于候选时延的实验代理分，未经主观 MOS 校准",10,0xffc6a8b5);
        details.addView(foot);
    }
    private int dp(int a){return (int)(context.getResources().getDisplayMetrics().density*a+0.5f);}
    private TextView txt(String s,int sp,int color){TextView v=new TextView(context);v.setText(s);v.setTextColor(color);v.setTextSize(sp);v.setGravity(Gravity.CENTER_VERTICAL);v.setPadding(dp(2),dp(2),dp(2),dp(2));return v;}
    private Button btn(String s){Button b=new Button(context);b.setText(s);b.setAllCaps(false);b.setTextSize(11);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);return b;}
    public void show(){if(!attached){wm.addView(frame,lp);attached=true;}}
    public void close(){if(attached){wm.removeViewImmediate(frame);attached=false;}}
    public void status(String s){status.setText(s);}
    public void diagnostics(String s){diagnostics.setText(s);}
    public void prompt(String s){prompt.setText(s.length()>54?s.substring(0,54)+"…":s);}
    public void matched(long time,String source){
        latency.setText(time+" ms");chart.add(time);
        status.setText("已匹配："+("manual".equals(source)?"手动起点":("scene_change_proxy".equals(source)?"画面变化代理起点":"自动目标候选起点")));
    }
    /** Called on main/UI thread whenever new measurement arrives or every 1.2 seconds. */
    public void updateScore(MosScorer.Snapshot s,long nowElapsedMs){
        if(!s.available){
            mos.setText("--");miniMos.setText("--");
            scoreInfo.setText("最近10分钟无有效事件 · 等待测量");
            return;
        }
        String value=String.format(Locale.US,"%.2f",s.value);
        mos.setText(value);miniMos.setText(value);
        long ageSeconds=Math.max(0,(nowElapsedMs-s.latestTimeMs)/1000);
        String age=ageSeconds<60?(ageSeconds+"秒前"):((ageSeconds/60)+"分钟前");
        String source=s.manualCount>0 && s.automaticCount>0?"自动+手动":(s.manualCount>0?"手动":"自动");
        scoreInfo.setText("近10分钟 "+s.sampleCount+"次 | "+source+" | 更新于"+age+
            (s.lowConfidence()?" | 少量样本":""));
    }
}

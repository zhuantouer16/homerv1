package org.aimos.haomamos;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;

public final class MainActivity extends Activity {
    private static final int REQUEST_CAPTURE=31, REQUEST_EXPORT=32, REQUEST_NOTIFICATION=33;
    private CheckBox autoSwitch;
    private TextView status,objectLabel,ocrLabel;
    private SeekBar objectSeek,ocrSeek;
    private SharedPreferences preferences;
    private MediaProjectionManager projectionManager;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        preferences=getSharedPreferences("haoma",MODE_PRIVATE);
        projectionManager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        buildUi();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},REQUEST_NOTIFICATION);
    }
    private TextView text(String message,int sp,int color){
        TextView v=new TextView(this);v.setText(message);v.setTextColor(color);v.setTextSize(sp);
        v.setPadding(dp(4),dp(8),dp(4),dp(8));return v;
    }
    private int dp(int x){return (int)(getResources().getDisplayMetrics().density*x+0.5f);}
    private Button button(String t,LinearLayout layout,View.OnClickListener listener){
        Button b=new Button(this);b.setText(t);b.setAllCaps(false);layout.addView(b);b.setOnClickListener(listener);return b;
    }
    private void buildUi(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        LinearLayout root=new LinearLayout(this);root.setPadding(dp(18),dp(18),dp(18),dp(22));root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247,249,252));scroll.addView(root);
        TextView title=text("好马 · AI MOS 实时测试助手",24,Color.rgb(35,59,100));title.setTypeface(null,Typeface.BOLD);root.addView(title);
        root.addView(text("方案 A · 安卓试验版 v0.3\n屏幕实时显示候选时延和实验性 AI MOS（1–5 分）。仅在出现有效配对事件时更新分数，不是经过主观校准的 AI MOS。",14,Color.DKGRAY));
        status=text("尚未启动采集",16,Color.rgb(9,105,84));root.addView(status);
        button("① 授予悬浮窗权限",root,v->{Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName()));startActivity(i);});
        button("② 开始测试 / 请求录屏授权",root,v->startCapture());
        button("停止测试",root,v->{Intent i=new Intent(this,CaptureService.class);i.setAction(CaptureService.ACTION_STOP);startService(i);status.setText("已请求停止");});
        button("导出含实验 MOS 的 CSV",root,v->exportCsv());
        autoSwitch=new CheckBox(this);autoSwitch.setText("允许自动目标追踪 + 场景变化候选检测（实验性；需先稳定画面）");
        autoSwitch.setChecked(preferences.getBoolean("auto",true));root.addView(autoSwitch);
        root.addView(text("检测区域：按照手机屏幕高度百分比配置。识别区域建议避开顶部 MOS 悬浮窗及底部按钮区域。摄像头预览在好马不同版本可能发生变化。",13,Color.DKGRAY));
        objectLabel=text("目标检测区域下边界",14,Color.BLACK);root.addView(objectLabel);
        objectSeek=new SeekBar(this);objectSeek.setMax(75);objectSeek.setProgress(preferences.getInt("objectBottom",60)-15);root.addView(objectSeek);
        ocrLabel=text("文字识别区域上边界",14,Color.BLACK);root.addView(ocrLabel);
        ocrSeek=new SeekBar(this);ocrSeek.setMax(60);ocrSeek.setProgress(preferences.getInt("ocrTop",35)-20);root.addView(ocrSeek);
        objectSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){objectLabel.setText("目标检测区域：屏幕高度 12% - "+(p+15)+"%");}
            public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
        });
        ocrSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){ocrLabel.setText("文字识别区域：屏幕高度 "+(p+20)+"% - 85%");}
            public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
        });
        objectLabel.setText("目标检测区域：屏幕高度 12% - "+(objectSeek.getProgress()+15)+"%");
        ocrLabel.setText("文字识别区域：屏幕高度 "+(ocrSeek.getProgress()+20)+"% - 85%");
        root.addView(text("重要：\n• Android 14+ 录屏授权请选择“整个屏幕”，不要仅共享此助手应用。\n• 启动后手动打开好马出行模式；保持录屏状态。\n• 自动追踪目标失败时，会尝试从相对稳定的摄像头预览中发现画面变化；持续移动镜头时无法可靠定义障碍物出现时刻。\n• 悬浮窗新增采集帧、OCR提示、自动起点及成功配对诊断计数；“手动标记目标出现”仅用于验证流程。\n• 若好马使用安全画面阻止截屏，OCR/目标检测可能无法工作。\n• 实验 AI MOS 基于真实候选时延的规定映射：近10分钟至多20次，70%中位数分+30%P90分。无法证明识别正确或漏报情况，非正式 MOS。\n• 测量事件到来时才更新分数；无事件时不随机变化，超过10分钟无有效样本将显示 --。\n• 所有帧仅在手机内存中处理，不上传视频；CSV 由你主动导出。\n• 请在安全的室内环境测试，勿在真实交通环境依赖本工具判断障碍物。",13,Color.rgb(92,94,102)));
        setContentView(scroll);
    }
    private void startCapture(){
        if(!Settings.canDrawOverlays(this)){
            new AlertDialog.Builder(this).setMessage("请先授予悬浮窗权限。").setPositiveButton("去设置",(d,w)->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())))).setNegativeButton("取消",null).show();return;
        }
        preferences.edit().putBoolean("auto",autoSwitch.isChecked()).putInt("objectBottom",objectSeek.getProgress()+15)
            .putInt("ocrTop",ocrSeek.getProgress()+20).apply();
        startActivityForResult(projectionManager.createScreenCaptureIntent(),REQUEST_CAPTURE);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==REQUEST_CAPTURE){
            if(result!=RESULT_OK || data==null){Toast.makeText(this,"未授予录屏权限",Toast.LENGTH_SHORT).show();return;}
            Intent service=new Intent(this,CaptureService.class);
            service.setAction(CaptureService.ACTION_START);
            service.putExtra(CaptureService.EXTRA_RESULT_CODE,result);
            service.putExtra(CaptureService.EXTRA_RESULT_DATA,data);
            try{startForegroundService(service);status.setText("采集服务已请求启动；现在请打开好马出行模式");}
            catch(Exception e){status.setText("启动失败："+e.getMessage());}
        }
        if(request==REQUEST_EXPORT && result==RESULT_OK && data!=null){
            try(FileInputStream in=new FileInputStream(new File(getFilesDir(),"haoma_events_v02.csv"));OutputStream out=getContentResolver().openOutputStream(data.getData())){
                if(out==null)throw new IllegalStateException("导出目标不存在");byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1)out.write(buf,0,n);
                Toast.makeText(this,"日志已导出",Toast.LENGTH_LONG).show();
            }catch(Exception e){new AlertDialog.Builder(this).setMessage("导出失败："+e.getMessage()).setPositiveButton("确定",null).show();}
        }
    }
    private void exportCsv(){
        File f=new File(getFilesDir(),"haoma_events_v02.csv");
        if(!f.exists()){Toast.makeText(this,"暂无日志，先完成一次测试",Toast.LENGTH_SHORT).show();return;}
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/csv");i.putExtra(Intent.EXTRA_TITLE,"haoma_events_v02.csv");startActivityForResult(i,REQUEST_EXPORT);
    }
}

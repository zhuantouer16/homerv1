package org.aimos.haomamos;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetector;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Experimental single-phone instrument: preview object candidate -> new OCR guidance.
 * Displays an event-driven latency-only experimental AI MOS proxy, NOT a calibrated AI MOS.
 */
public final class CaptureService extends Service {
    public static final String ACTION_START="org.aimos.haomamos.START";
    public static final String ACTION_STOP="org.aimos.haomamos.STOP";
    public static final String EXTRA_RESULT_CODE="result_code";
    public static final String EXTRA_RESULT_DATA="result_data";
    private static final String CHANNEL="capture",TAG="HaomaMosProbe";
    private static final int NOTIFICATION_ID=10;
    private static final long SAMPLE_GAP_MS=350;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private HandlerThread cameraThread;
    private Handler cameraHandler,ui;
    private OverlayPanel overlay;
    private ObjectDetector detector;
    private TextRecognizer ocr;
    private final AtomicBoolean busy=new AtomicBoolean(false);
    private final EventCorrelator correlator=new EventCorrelator();
    private final ObjectTrigger trigger=new ObjectTrigger();
    private final SceneChangeTrigger sceneTrigger=new SceneChangeTrigger();
    private final PromptFilter promptFilter=new PromptFilter();
    private final MosScorer scorer=new MosScorer();
    private final Runnable scoreTicker=new Runnable(){
        @Override public void run(){
            if(!running || overlay==null)return;
            overlay.updateScore(scorer.snapshot(SystemClock.elapsedRealtime()),SystemClock.elapsedRealtime());
            overlay.diagnostics("采集帧 "+frameCount+" | OCR提示 "+ocrPromptCount+" | 自动起点 "+(autoTrackCount+autoSceneCount)+
                " (追踪"+autoTrackCount+"/画面"+autoSceneCount+") | 有效配对 "+matchCount+
                (useAuto?"":" | 自动触发已关闭"));
            if(useAuto && frameCount>15 && autoTrackCount+autoSceneCount==0 && manualCount==0 && !sceneTrigger.isReady())
                overlay.status("自动触发等待画面稳定；将新物体移入镜头，避免持续晃动手机");
            ui.postDelayed(this,1200);
        }
    };
    private volatile boolean running=false;
    private long lastFrameMs=0;
    private boolean useAuto=true;
    private int objBottomPct=60,ocrTopPct=35;
    private volatile int frameCount=0;
    private int ocrErrors=0,objectErrors=0,ocrPromptCount=0,autoTrackCount=0,autoSceneCount=0,matchCount=0,manualCount=0;

    @Override public void onCreate(){super.onCreate();ui=new Handler(getMainLooper());}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i!=null && ACTION_STOP.equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(i!=null && ACTION_START.equals(i.getAction())){
            if(running){Log.w(TAG,"Already capturing; fresh authorization needed for a new session");return START_NOT_STICKY;}
            try{
                startNotification();
                int code=i.getIntExtra(EXTRA_RESULT_CODE,0);
                @SuppressWarnings("deprecation") Intent token=(Intent)i.getParcelableExtra(EXTRA_RESULT_DATA);
                if(token==null || code==0)throw new IllegalArgumentException("无有效录屏授权");
                start(code,token);
            }catch(Exception e){Log.e(TAG,"start failed",e);if(overlay!=null)overlay.status("启动失败: "+e.getClass().getSimpleName());stopSelf();}
        }
        return START_NOT_STICKY;
    }
    private void startNotification(){
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"AI MOS 屏幕测量",NotificationManager.IMPORTANCE_LOW));
        Intent open=new Intent(this,MainActivity.class);
        PendingIntent pOpen=PendingIntent.getActivity(this,1,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent stop=new Intent(this,CaptureService.class).setAction(ACTION_STOP);
        PendingIntent pStop=PendingIntent.getService(this,2,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification notice=new Notification.Builder(this,CHANNEL)
            .setContentTitle("AI MOS 实验评分测量中")
            .setContentText("屏幕本机分析，不上传画面；点击可返回设置")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(pOpen)
            .setOngoing(true).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"停止采集",pStop).build()).build();
        if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION_ID,notice,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTIFICATION_ID,notice);
    }
    private void start(int code,Intent token){
        android.content.SharedPreferences p=getSharedPreferences("haoma",MODE_PRIVATE);
        useAuto=p.getBoolean("auto",true);objBottomPct=p.getInt("objectBottom",60);ocrTopPct=p.getInt("ocrTop",35);
        detector=ObjectDetection.getClient(new ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE).enableMultipleObjects().build());
        ocr=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        overlay=new OverlayPanel(this,()->{
            long now=SystemClock.elapsedRealtime();
            if(correlator.begin("manual",now)){manualCount++;overlay.status("已手动标记目标时刻；等待新提示");logEvent("start","manual",now,now,-1,"","manual mark");}
            else overlay.status("当前事件尚未结束，请稍后标记");
        },this::stopSelf);
        overlay.show();
        overlay.status("准备采集…请打开好马出行模式");
        cameraThread=new HandlerThread("screen-capture-reader");cameraThread.start();cameraHandler=new Handler(cameraThread.getLooper());
        MediaProjectionManager mgr=(MediaProjectionManager)getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        projection=mgr.getMediaProjection(code,token);
        projection.registerCallback(new MediaProjection.Callback(){
            @Override public void onStop(){ui.post(()->{if(running){if(overlay!=null)overlay.status("系统已停止录屏");stopSelf();}});}
        },ui);
        WindowManager wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        Point sz=new Point();wm.getDefaultDisplay().getRealSize(sz);
        DisplayMetrics dm=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(dm);
        int vw=Math.max(320,sz.x/2),vh=Math.max(560,sz.y/2);
        reader=ImageReader.newInstance(vw,vh,PixelFormat.RGBA_8888,2);
        reader.setOnImageAvailableListener(r->onFrameAvailable(r),cameraHandler);
        virtualDisplay=projection.createVirtualDisplay("HaomaMosScreen",vw,vh,dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,cameraHandler);
        running=true;
        correlator.reset();trigger.reset();sceneTrigger.reset();promptFilter.reset();scorer.reset();
        frameCount=0;ocrErrors=0;objectErrors=0;ocrPromptCount=0;autoTrackCount=0;autoSceneCount=0;matchCount=0;manualCount=0;lastFrameMs=0;
        ui.removeCallbacks(scoreTicker);ui.post(scoreTicker);
        logEvent("session_start","",SystemClock.elapsedRealtime(),0,-1,"","auto="+useAuto+";objBottom="+objBottomPct+";ocrTop="+ocrTopPct);
        overlay.status("正在采集 | 先等基线稳定，再放入目标");
    }
    private void onFrameAvailable(ImageReader imageReader){
        Image image=null;
        try{
            image=imageReader.acquireLatestImage();
            if(image==null)return;
            long sampled=SystemClock.elapsedRealtime();
            if(!running || sampled-lastFrameMs<SAMPLE_GAP_MS || !busy.compareAndSet(false,true))return;
            lastFrameMs=sampled;
            Bitmap screen=toBitmap(image);
            if(screen==null){busy.set(false);return;}
            processScreenshot(screen,sampled);
        }catch(Exception e){Log.e(TAG,"capture frame failed",e);busy.set(false);}
        finally{if(image!=null)image.close();}
    }
    private static Bitmap toBitmap(Image image){
        Image.Plane[] planes=image.getPlanes();if(planes.length==0)return null;
        Image.Plane plane=planes[0];ByteBuffer src=plane.getBuffer();src.rewind();
        int width=image.getWidth(),height=image.getHeight();
        int pixelStride=plane.getPixelStride(),rowStride=plane.getRowStride();
        if(pixelStride!=4 || rowStride<width*4)return null;
        // Pack rows explicitly: ImageReader may not allocate padding after the final row.
        ByteBuffer packed=ByteBuffer.allocateDirect(width*height*4);
        byte[] row=new byte[width*4];
        for(int y=0;y<height;y++){
            int offset=y*rowStride;
            if(offset+row.length>src.limit())return null;
            src.position(offset);src.get(row);packed.put(row);
        }
        packed.rewind();
        Bitmap frame=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        frame.copyPixelsFromBuffer(packed);
        return frame;
    }
    private static Bitmap crop(Bitmap source,float l,float t,float r,float b){
        int x=Math.max(0,Math.min(source.getWidth()-2,Math.round(source.getWidth()*l)));
        int y=Math.max(0,Math.min(source.getHeight()-2,Math.round(source.getHeight()*t)));
        int endX=Math.min(source.getWidth(),Math.max(x+2,Math.round(source.getWidth()*r)));
        int endY=Math.min(source.getHeight(),Math.max(y+2,Math.round(source.getHeight()*b)));
        return Bitmap.createBitmap(source,x,y,endX-x,endY-y);
    }
    private void processScreenshot(Bitmap screen,long captureMs){
        if(!running){screen.recycle();busy.set(false);return;}
        frameCount++;
        Bitmap objBmp=crop(screen,0.05f,0.12f,0.95f,objBottomPct/100f);
        // Avoid including the guidance text area in visual-change trigger; otherwise a
        // freshly displayed OCR prompt itself would look like a new scene event.
        float sceneBottom=Math.min(objBottomPct/100f,ocrTopPct/100f-0.025f);
        if(sceneBottom<0.165f)sceneBottom=0.28f;
        Bitmap sceneBmp=useAuto?crop(screen,0.08f,0.13f,0.92f,sceneBottom):null;
        Bitmap ocrBmp=crop(screen,0.06f,ocrTopPct/100f,0.95f,0.85f);
        screen.recycle();
        // Sequential frame pipeline preserves the candidate-event-before-text matching order.
        if(!useAuto){objBmp.recycle();runOcr(ocrBmp,captureMs);return;}
        // Camera-preview visual novelty is a weak fallback when ML Kit tracking IDs
        // are unavailable or never produce a new stable object. It is NOT ground truth
        // obstacle appearance, and requires a stable baseline.
        final long sceneCandidate=sceneTrigger.observe(sceneBmp,captureMs);
        sceneBmp.recycle();
        final long[] trackedCandidate={-1L};
        detector.process(InputImage.fromBitmap(objBmp,0))
            .addOnSuccessListener(found->{
                List<Integer> ids=new ArrayList<>();
                for(DetectedObject object:found){
                    Rect b=object.getBoundingBox();
                    if(b.width()*b.height()>=0.004*objBmp.getWidth()*objBmp.getHeight())ids.add(object.getTrackingId());
                }
                trackedCandidate[0]=trigger.observe(ids,captureMs);
            })
            .addOnFailureListener(error->{
                objectErrors++;
                if(objectErrors<=3)overlay.status("目标检测不可用（需检查 ML Kit 模型/网络），可手动标记");
                Log.w(TAG,"object detector error",error);
            })
            .addOnCompleteListener(task->{
                long onset=trackedCandidate[0]>=0?trackedCandidate[0]:sceneCandidate;
                String source=trackedCandidate[0]>=0?"auto_candidate":"scene_change_proxy";
                if(onset>=0 && correlator.begin(source,onset)){
                    if(trackedCandidate[0]>=0)autoTrackCount++; else autoSceneCount++;
                    overlay.status(trackedCandidate[0]>=0?
                        "自动识别到新追踪目标；等待文字提示":
                        "自动检测到场景变化（代理事件）；等待文字提示");
                    logEvent("start",source,onset,onset,-1,"",
                        trackedCandidate[0]>=0?"new stable tracking ID, unverified object":
                        "preview visual change proxy, NOT confirmed obstacle; motion may false-trigger");
                }
                objBmp.recycle();runOcr(ocrBmp,captureMs);
            });
    }
    private void runOcr(Bitmap bitmap,long captureMs){
        if(!running){bitmap.recycle();busy.set(false);return;}
        ocr.process(InputImage.fromBitmap(bitmap,0))
            .addOnSuccessListener(result->{
                List<String> lines=new ArrayList<>();
                for(Text.TextBlock block:result.getTextBlocks())
                    for(Text.Line line:block.getLines())lines.add(line.getText());
                List<String> newPrompts=promptFilter.ingest(lines,captureMs);
                for(String value:newPrompts){
                    ocrPromptCount++;
                    overlay.prompt(value);
                    logEvent("prompt","ocr",captureMs,captureMs,-1,value,"new OCR guidance text; unverified semantics");
                    EventCorrelator.Event match=correlator.onPrompt(value,captureMs);
                    if(match!=null){
                        if(match.durationMs()<100){
                            overlay.status("同一采样帧触发/回应：时间分辨率不足");
                            logEvent("ambiguous",match.source,match.startMs,match.endMs,match.durationMs(),value,"too close to sampling resolution");
                        }else{
                            long delay=match.durationMs();
                            MosScorer.Snapshot updated=null;
                            if(scorer.add(delay,"manual".equals(match.source),captureMs)){
                                updated=scorer.snapshot(captureMs);
                                overlay.updateScore(updated,SystemClock.elapsedRealtime());
                            }
                            matchCount++;
                            overlay.matched(delay,match.source);
                            logEvent("candidate_match",match.source,match.startMs,match.endMs,delay,value,
                                "weak temporal pairing; experimental latency-only MOS; not semantically verified",updated);
                        }
                    }else overlay.status("检测到文字提示，但没有对应目标起点");
                }
            }).addOnFailureListener(error->{
                ocrErrors++;if(ocrErrors<=3)overlay.status("OCR 识别失败："+error.getClass().getSimpleName());
                Log.w(TAG,"ocr failure",error);
            }).addOnCompleteListener(task->{
                bitmap.recycle();busy.set(false);
                EventCorrelator.Event missed=correlator.tick(SystemClock.elapsedRealtime());
                if(missed!=null){
                    overlay.status("候选目标 8 秒内未匹配到文字提示");
                    logEvent("timeout",missed.source,missed.startMs,missed.endMs,-1,"","not proof of miss; OCR or tracking may have failed");
                }
            });
    }
    private static String quote(String s){return "\""+(s==null?"":s.replace("\"","\"\"").replace("\r"," ").replace("\n"," "))+"\"";}
    private synchronized void logEvent(String type,String source,long t0,long t1,long latency,String text,String note){
        logEvent(type,source,t0,t1,latency,text,note,null);
    }
    private synchronized void logEvent(String type,String source,long t0,long t1,long latency,String text,String note,MosScorer.Snapshot score){
        File csv=new File(getFilesDir(),"haoma_events_v02.csv");boolean first=!csv.exists()||csv.length()==0;
        try(FileOutputStream out=new FileOutputStream(csv,true)){
            if(first)out.write("logged_at_utc,event_type,source,t0_elapsed_ms,t1_elapsed_ms,candidate_latency_ms,ocr_prompt,note,mos_experimental,mos_sample_count,mos_model\n".getBytes(StandardCharsets.UTF_8));
            String scoreStr=score!=null&&score.available?String.format(java.util.Locale.US,"%.3f",score.value):"";
            String countStr=score!=null&&score.available?Integer.toString(score.sampleCount):"";
            String row=quote(Instant.now().toString())+","+quote(type)+","+quote(source)+","+t0+","+t1+","+(latency<0?"":latency)+","+quote(text)+","+quote(note)+","+scoreStr+","+countStr+","+quote(scoreStr.isEmpty()?"":MosScorer.MODEL_ID)+"\n";
            out.write(row.getBytes(StandardCharsets.UTF_8));
        }catch(Exception e){Log.e(TAG,"csv write failure",e);}
    }
    @Override public void onDestroy(){
        running=false;
        if(ui!=null)ui.removeCallbacks(scoreTicker);
        try{if(reader!=null){reader.setOnImageAvailableListener(null,null);}}catch(Exception ignore){}
        try{if(virtualDisplay!=null)virtualDisplay.release();}catch(Exception ignore){}
        try{if(reader!=null)reader.close();}catch(Exception ignore){}
        try{if(projection!=null)projection.stop();}catch(Exception ignore){}
        try{if(cameraThread!=null)cameraThread.quitSafely();}catch(Exception ignore){}
        try{if(overlay!=null)overlay.close();}catch(Exception ignore){}
        try{if(detector!=null)detector.close();}catch(Exception ignore){}
        try{if(ocr!=null)ocr.close();}catch(Exception ignore){}
        super.onDestroy();
    }
}

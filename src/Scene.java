package local.onechime.wx;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.*;

final class Scene extends View {
    private Bitmap wall,face;
    Runnable onPainted;
    private boolean reported;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Typeface thin=Typeface.create("sans-serif-light",Typeface.NORMAL);
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private int generation;
    private boolean compact;
    private final RectF dst=new RectF();
    private final Path clip=new Path();
    private final SimpleDateFormat clock=new SimpleDateFormat("HH:mm",Locale.CHINA);
    private final SimpleDateFormat date=new SimpleDateFormat("M月d日   EEEE",Locale.CHINA);
    Scene(Context c,boolean compact) {
        super(c);
        this.compact=compact;
        setBackgroundColor(0xff0c2556);
        setContentDescription(compact?"全屏提醒缩略图":"有一条新消息，轻触关闭");
    }
    void display(String id) {
        final int request=++generation;
        Context app=getContext().getApplicationContext();
        reported=false;
        wall=Art.cached(app,id,false);
        face=Art.cached(app,id,true);
        invalidate();
        if (wall!=null && face!=null) return;
        Art.worker.execute(()->{
            Bitmap sky=Art.safeRead(app,id,false),portrait=Art.safeRead(app,id,true);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                if (generation!=request) return;
                wall=sky;
                face=portrait;
                if (wall==null || face==null) Trace.event(app,"全屏图片加载不完整");
                invalidate();
            });
        });
    }
    private void photo(Canvas c,Bitmap b,float cx,float cy,float w,float h) {
        if (b==null || b.getWidth()==0 || b.getHeight()==0) return;
        float s=Math.max(w/b.getWidth(),h/b.getHeight());
        float dx=b.getWidth()*s/2,dy=b.getHeight()*s/2;
        dst.set(cx-dx,cy-dy,cx+dx,cy+dy);
        p.setColor(Color.WHITE);
        c.drawBitmap(b,null,dst,p);
    }
    private void text(Canvas c,String message,float x,float y,float size,Typeface font,int color) {
        p.setColor(color);
        p.setTypeface(font);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size);
        p.setShadowLayer(size*.24f,0,size*.04f,0x99041530);
        c.drawText(message,x,y,p);
        p.clearShadowLayer();
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(),h=getHeight(),x=w/2;
        if (w<1 || h<1) return;
        float unit=Math.min(w,h*.54f)/390f;
        photo(c,wall,x,h/2,w,h);
        p.setShader(new LinearGradient(0,0,0,h,new int[]{0x46041329,0x25071432,0x51051532,0x0a091832,0x7c041027},
            new float[]{0,.32f,.54f,.71f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);
        p.setShader(null);
        Date now=new Date();
        text(c,clock.format(now),x,.198f*h,71*unit,thin,Color.WHITE);
        text(c,date.format(now),x,.198f*h+30*unit,16*unit,Typeface.DEFAULT,0xfff2f5ff);
        float y=.438f*h, r=56*unit;
        p.setColor(0x18ffffff); c.drawCircle(x,y,r+10*unit,p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(.85f*unit); p.setColor(0x60ffffff);
        c.drawCircle(x,y,r+10*unit,p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xf0ffffff); c.drawCircle(x,y,r+2.5f*unit,p);
        clip.reset(); clip.addCircle(x,y,r,Path.Direction.CW);
        c.save(); c.clipPath(clip);
        photo(c,face,x,y,r*2,r*2);
        c.restore();
        text(c,"有一条新消息",x,y+101*unit,23*unit,medium,Color.WHITE);
        float base=y+124*unit;
        float[] wave={3,7,12,7,3};
        p.setStrokeWidth(2.2f*unit); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(0xfff6d9aa);
        for (int i=0;i<5;i++) {
            float xx=x+(i-2)*5*unit;
            c.drawLine(xx,base-wave[i]*unit/2,xx,base+wave[i]*unit/2,p);
        }
        if (!compact) text(c,"轻触关闭",x,h*.938f,15*unit,Typeface.DEFAULT,0xefffffff);
        if (!reported && wall!=null && face!=null && onPainted!=null) {
            reported=true;
            int ticket=generation;
            post(()->{ if (ticket==generation && onPainted!=null) onPainted.run(); });
        }
    }
}

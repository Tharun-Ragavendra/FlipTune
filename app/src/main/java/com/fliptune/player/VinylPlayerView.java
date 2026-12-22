package com.fliptune.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.session.MediaController;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.TextView;

/** The same viewport-scaled native controls are used by both cover window modes. */
class VinylPlayerView extends FrameLayout {
    private static final int BG=0xff101218, INK=0xfff3f0e9, MUTED=0xff9ba0ac,
            MINT=0xffa6e3c7, PANEL=0xff242932, PINK=0xfff19aab;
    final View pad;
    private final TextView title,artist,timer;
    private final Vinyl vinyl;
    private final IconControl previous,play,next,repeat,heart,close;
    private final ProgressStrip progress;
    private final MediaExtras.Repeat repeatState=new MediaExtras.Repeat();
    private float scale=1,ox,oy;
    private boolean portrait;
    private long noticeUntil;
    private String notice="";
    private Bitmap lastArt;

    VinylPlayerView(Context c,Runnable onClose,Runnable onTimer) {
        super(c);
        setBackgroundColor(BG);
        setClipChildren(true);
        setOnTouchListener((v,e)->true);
        vinyl=new Vinyl(c); addView(vinyl);
        title=label("No music playing",INK,true); title.setMaxLines(2); addView(title);
        artist=label("Start a music app",MUTED,false); artist.setMaxLines(1); addView(artist);
        progress=new ProgressStrip(c); addView(progress);
        previous=icon(c,"prev","Previous track",()->transport("prev"));
        play=icon(c,"play","Play or pause",()->transport("play"));
        next=icon(c,"next","Next track",()->transport("next"));
        repeat=icon(c,"repeat","Repeat",()->{showNotice(repeatState.toggle(Media.active(getContext())));startRepeatPolling();});
        heart=icon(c,"heart","Favorite",()->showNotice(MediaExtras.toggleFavorite(getContext(),Media.active(getContext()))));
        close=icon(c,"close","Return to Samsung cover screen",onClose);
        timer=label("∞ Never",MINT,true);timer.setMaxLines(1);timer.setGravity(Gravity.CENTER);
        timer.setContentDescription("Change screen timeout");
        timer.setOnClickListener(v->onTimer.run()); addView(timer);
        pad=new View(c);
        pad.setContentDescription("Blank keep-awake area");
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        pad.setOnTouchListener((v,e)->true);addView(pad);
    }

    private TextView label(String text,int color,boolean strong){
        TextView v=new TextView(getContext());
        v.setText(text);v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif",strong?Typeface.BOLD:Typeface.NORMAL));
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setIncludeFontPadding(false); v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }
    private IconControl icon(Context c,String kind,String desc,Runnable action){
        IconControl b=new IconControl(c,kind);
        b.setContentDescription(desc); b.setOnClickListener(v->action.run()); addView(b);return b;
    }
    private void transport(String action){
        if(!Media.control(getContext(),action))showNotice("Control unavailable");
        else refresh();
    }
    private void showNotice(String text){
        notice=text;noticeUntil=SystemClock.elapsedRealtime()+2400L;refresh();
    }
    private final Runnable repeatPoll=new Runnable(){
        @Override public void run(){
            if(!isAttachedToWindow()||!isShown()||getWindowVisibility()!=VISIBLE||!repeatState.hasLocal())return;
            repeatState.tick(Media.active(getContext()));
            if(repeatState.hasLocal())postDelayed(this,180);
        }
    };
    private void startRepeatPolling(){removeCallbacks(repeatPoll);if(repeatState.hasLocal())post(repeatPoll);}
    @Override protected void onDetachedFromWindow(){removeCallbacks(repeatPoll);super.onDetachedFromWindow();}
    void setTimer(String message){
        if(!message.contentEquals(timer.getText()))timer.setText(message);
    }
    void refresh(){
        MediaController mc=Media.active(getContext());
        repeatState.tick(mc);
        String song=Media.title(mc);
        String by=SystemClock.elapsedRealtime()<noticeUntil?notice:Media.artist(mc);
        if(!song.contentEquals(title.getText()))title.setText(song);
        if(!by.contentEquals(artist.getText()))artist.setText(by);
        boolean music=Media.playing(mc);
        play.setActive(music);
        play.setContentDescription(music?"Pause":"Play");
        heart.setActive(MediaExtras.favorite(getContext(),mc));
        heart.setContentDescription(heart.active?"Remove favorite":"Add favorite");
        repeat.setActive(repeatState.localActive(mc));
        repeat.setContentDescription(repeatState.localActive(mc)?"Turn off repeat one":"Repeat");
        vinyl.setPlaying(music);
        Bitmap b=Media.art(mc);
        if(b!=lastArt){lastArt=b;vinyl.setArt(b);}
        long d=MediaExtras.duration(mc),p=MediaExtras.position(mc);
        progress.setFraction(d>0&&p>=0?Math.min(1f,p/(float)d):0f);
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);
        if(w<=0)w=512;if(h<=0)h=260;
        setMeasuredDimension(w,h);
        portrait=w<h*1.25f;
        float dw=portrait?260:512,dh=portrait?512:260;
        scale=Math.min(w/dw,h/dh);
        ox=(w-dw*scale)/2f;oy=(h-dh*scale)/2f;
        position(false);
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){position(true);}
    private void textSize(TextView v,float size){
        float p=Math.max(1,size*scale);if(Math.abs(v.getTextSize()-p)>.5f)v.setTextSize(TypedValue.COMPLEX_UNIT_PX,p);
    }
    private void place(View v,float x,float y,float w,float h,boolean layout){
        int l=Math.round(ox+x*scale),t=Math.round(oy+y*scale);
        int r=Math.round(ox+(x+w)*scale),b=Math.round(oy+(y+h)*scale);
        if(layout)v.layout(l,t,r,b);
        else v.measure(MeasureSpec.makeMeasureSpec(Math.max(1,r-l),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(1,b-t),MeasureSpec.EXACTLY));
    }
    private void position(boolean layout){
        if(!layout){textSize(title,portrait?27:28);textSize(artist,portrait?19:17);textSize(timer,16);}
        if(!portrait){
            place(vinyl,9,10,207,207,layout);
            place(title,229,14,232,67,layout);
            place(artist,230,83,267,27,layout);
            place(progress,230,115,266,8,layout);
            place(previous,229,133,78,66,layout);
            place(play,307,130,98,72,layout);
            place(next,405,133,90,66,layout);
            place(repeat,237,205,94,47,layout);
            place(heart,342,205,114,47,layout);
            place(close,466,7,41,45,layout);
            place(timer,74,223,142,29,layout);
            place(pad,11,222,51,29,layout);
        }else{
            place(vinyl,24,8,212,212,layout);
            place(close,216,8,40,44,layout);
            place(title,15,232,230,68,layout);
            place(artist,15,303,230,25,layout);
            place(progress,15,337,230,7,layout);
            place(previous,14,353,70,66,layout);
            place(play,84,349,92,74,layout);
            place(next,176,353,70,66,layout);
            place(repeat,25,430,93,43,layout);
            place(heart,142,430,93,43,layout);
            place(timer,72,477,170,28,layout);
            place(pad,12,477,52,28,layout);
        }
    }

    private static final class ProgressStrip extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private float fraction;
        ProgressStrip(Context c){super(c);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void setFraction(float f){if(Math.abs(fraction-f)>.001f){fraction=f;invalidate();}}
        @Override protected void onDraw(Canvas c){
            float h=getHeight(),w=getWidth();p.setColor(0xff353a45);
            c.drawRoundRect(0,h*.16f,w,h*.84f,h*.34f,h*.34f,p);
            if(fraction>0){p.setColor(MINT);c.drawRoundRect(0,h*.16f,w*fraction,h*.84f,h*.34f,h*.34f,p);}
        }
    }

    private static final class IconControl extends View{
        private final String kind;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean active;
        IconControl(Context c,String kind){super(c);this.kind=kind;setClickable(true);setFocusable(true);}
        void setActive(boolean a){if(active!=a){active=a;invalidate();}}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");
        }
        @Override protected void drawableStateChanged(){super.drawableStateChanged();invalidate();}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),s=Math.min(w,h)/48f; if(s<=0)return;
            c.save();c.translate(w/2,h/2);c.scale(s,s);
            p.setStyle(Paint.Style.FILL);
            if("play".equals(kind)){
                p.setColor(isPressed()?0xff78c4a1:MINT);c.drawCircle(0,0,22,p);p.setColor(0xff14231c);
                if(active){c.drawRoundRect(-7,-10,-2,10,1,1,p);c.drawRoundRect(2,-10,7,10,1,1,p);}
                else {Path q=new Path();q.moveTo(-7,-11);q.lineTo(11,0);q.lineTo(-7,11);q.close();c.drawPath(q,p);}
            }else if("prev".equals(kind)||"next".equals(kind)){
                p.setColor(isPressed()?0xff3a4250:PANEL);c.drawCircle(0,0,19,p);
                p.setColor(INK);if("prev".equals(kind))c.scale(-1,1);
                Path q=new Path();q.moveTo(-9,-8);q.lineTo(4,0);q.lineTo(-9,8);q.close();c.drawPath(q,p);
                c.drawRoundRect(5,-9,8,9,1,1,p);
            }else if("heart".equals(kind)){
                p.setColor(isPressed()?0xff42434e:PANEL);
                c.drawRoundRect(-40,-21,40,21,16,16,p);
                p.setColor(active?PINK:INK);p.setStyle(active?Paint.Style.FILL:Paint.Style.STROKE);
                p.setStrokeWidth(2.2f);p.setStrokeJoin(Paint.Join.ROUND);
                Path q=new Path();q.moveTo(0,9);q.cubicTo(-22,-3,-11,-16,0,-7);
                q.cubicTo(11,-16,22,-3,0,9);q.close();c.drawPath(q,p);
            }else if("repeat".equals(kind)){
                p.setColor(isPressed()?0xff42434e:PANEL);
                c.drawRoundRect(-40,-21,40,21,16,16,p);
                p.setColor(active?MINT:INK);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.4f);
                p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
                Path q=new Path();q.moveTo(-12,0);q.lineTo(-12,-6);q.quadTo(-12,-10,-7,-10);
                q.lineTo(11,-10);q.moveTo(6,-15);q.lineTo(11,-10);q.lineTo(6,-5);
                q.moveTo(12,0);q.lineTo(12,6);q.quadTo(12,10,7,10);q.lineTo(-11,10);
                q.moveTo(-6,5);q.lineTo(-11,10);q.lineTo(-6,15);
                c.drawPath(q,p);
                if(active){p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(9);c.drawText("1",0,3,p);}
            }else if("close".equals(kind)){
                p.setColor(isPressed()?PANEL:MUTED);p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.6f);p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(-7,-7,7,7,p);c.drawLine(7,-7,-7,7,p);
            }
            p.setStyle(Paint.Style.FILL);c.restore();
        }
    }

    private static final class Vinyl extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private Bitmap album;
        private boolean playing;
        private long started;
        private float angle;
        Vinyl(Context c){super(c);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void setArt(Bitmap b){album=b;invalidate();}
        void setPlaying(boolean on){
            if(on!=playing){angle=currentAngle();started=SystemClock.elapsedRealtime();playing=on;invalidate();}
        }
        private float currentAngle(){return playing?(angle+(SystemClock.elapsedRealtime()-started)*.018f)%360f:angle;}
        @Override protected void onDraw(Canvas c){
            float s=Math.min(getWidth(),getHeight())/210f;
            if(s<=0)return;
            c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(s,s);
            // Original vinyl design with real media-session album artwork in the label.
            p.setStyle(Paint.Style.FILL);p.setColor(0xff252932);c.drawRoundRect(-103,-103,103,103,24,24,p);
            p.setColor(0xff0a0b0f);c.drawCircle(-4,2,94,p);
            p.setShader(new LinearGradient(-95,-95,94,98,new int[]{0xff343941,0xff111216,0xff15181d,0xff30353e},null,Shader.TileMode.CLAMP));
            c.drawCircle(-4,2,91,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.8f);
            for(int r=45;r<=87;r+=4){p.setColor(r%3==0?0xff353a42:0xff1b2027);c.drawCircle(-4,2,r,p);}
            p.setStyle(Paint.Style.FILL);
            c.save();c.translate(-4,2);c.rotate(currentAngle());
            p.setColor(0xffa6e3c7);c.drawCircle(0,0,40,p);
            if(album!=null&&!album.isRecycled()){
                Path clip=new Path();clip.addCircle(0,0,37,Path.Direction.CW);c.save();c.clipPath(clip);
                int side=Math.min(album.getWidth(),album.getHeight());
                Rect src=new Rect((album.getWidth()-side)/2,(album.getHeight()-side)/2,(album.getWidth()+side)/2,(album.getHeight()+side)/2);
                c.drawBitmap(album,src,new RectF(-37,-37,37,37),p);c.restore();
            }else{
                p.setColor(0xff18362c);c.drawCircle(0,0,35,p);
                p.setColor(MINT);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(17);c.drawText("FT",0,-1,p);
                p.setStrokeWidth(2);c.drawLine(0,13,16,13,p);
            }
            p.setColor(0xff080b0f);c.drawCircle(0,0,4,p);c.restore();
            // Stationary tonearm, angled over the record. 
            p.setColor(0xff414955);c.drawCircle(71,-76,14,p);
            p.setColor(0xffa9b0b8);c.drawCircle(71,-76,7,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setStrokeCap(Paint.Cap.ROUND);
            Path arm=new Path();arm.moveTo(71,-76);arm.lineTo(82,-21);arm.lineTo(49,25);c.drawPath(arm,p);
            p.setStyle(Paint.Style.FILL);p.setColor(0xffc9cfce);
            c.save();c.translate(47,28);c.rotate(35);c.drawRoundRect(-5,-8,5,8,2,2,p);c.restore();
            c.restore();
            if(playing&&isShown()&&getWindowVisibility()==VISIBLE)postInvalidateDelayed(50);
        }
    }
}

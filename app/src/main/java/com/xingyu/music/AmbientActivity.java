package com.xingyu.music;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import com.xingyu.music.ambient.*;
import com.xingyu.music.download.OfflineStore;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.PlaybackSnapshot;
import com.xingyu.music.playback.PlaybackService;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** New, independent native interface. Existing playback service and locked source/data files are untouched. */
public final class AmbientActivity extends Activity implements PlaybackService.Listener {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ArrayList<Song> library=new ArrayList<>();
    private final android.util.LruCache<String,Bitmap> artworkCache=new android.util.LruCache<>(12);
    private OfflineStore store;
    private PlaybackService player;
    private boolean bound,started,foreground,detail,dragSeek,importing;
    private int tab=0;
    private String filter="", artKey="", shownSong="";
    private FrameLayout surface;
    private LinearLayout content,body,nav;
    private AmbientBackdrop ambient;
    private Hero hero;
    private PlaybackSnapshot last;
    private TextView heading,label,count;
    private EditText search;
    private final int white=0xfff8f8f7,muted=0xffaeb7b6;
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){player=((PlaybackService.LocalBinder)b).getService();player.setListener(AmbientActivity.this);}
        public void onServiceDisconnected(ComponentName n){player=null;}
    };

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(0xff101111);getWindow().setNavigationBarColor(0xff101111);
        getWindow().getDecorView().setSystemUiVisibility(0);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        store=new OfflineStore(this);
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(0xff101111);
        surface=new FrameLayout(this);root.addView(surface,new FrameLayout.LayoutParams(-1,-1));
        root.setOnApplyWindowInsetsListener((v,insets)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());root.setPadding(i.left,i.top,i.right,i.bottom);}else root.setPadding(0,insets.getSystemWindowInsetTop(),0,insets.getSystemWindowInsetBottom());return insets;});
        ambient=new AmbientBackdrop(this);surface.addView(ambient,new FrameLayout.LayoutParams(-1,-1));
        content=vertical();surface.addView(content,new FrameLayout.LayoutParams(-1,-1));
        content.setPadding(dp(22),dp(16),dp(22),0);
        LinearLayout top=horizontal();top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headings=vertical();label=text("LUNAXY  /  AMBIENT",10,0xffa7bbb5,true);label.setLetterSpacing(.21f);
        heading=text("你的音乐",34,white,true);headings.addView(label);headings.addView(heading);
        top.addView(headings,new LinearLayout.LayoutParams(0,-2,1));
        Glyph add=new Glyph("add","导入本地音频",()->choose());top.addView(add,new LinearLayout.LayoutParams(dp(48),dp(48)));
        content.addView(top,new LinearLayout.LayoutParams(-1,-2));space(content,18);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        body=vertical();body.setPadding(0,0,0,dp(82));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        nav=horizontal();nav.setGravity(Gravity.CENTER);nav.setPadding(0,dp(4),0,dp(4));
        content.addView(nav,new LinearLayout.LayoutParams(-1,dp(62)));
        hero=new Hero();surface.addView(hero,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);refreshLibrary();showTab(0);
        bound=bindService(new Intent(this,PlaybackService.class),connection,BIND_AUTO_CREATE);
    }

    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);return l;}
    private TextView text(String s,float size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;
    }
    private GradientDrawable round(int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void space(LinearLayout l,int size){l.addView(new Space(this),new LinearLayout.LayoutParams(1,dp(size)));}
    private String time(long ms){long s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void refreshLibrary(){library.clear();for(OfflineStore.Record r:store.allByOrigin(OfflineStore.ORIGIN_LOCAL))if(r.exists())library.add(r.song);}
    private void showTab(int index){
        tab=index;filter="";heading.setText(index==0?"你的音乐":index==1?"搜索":"资料库");
        nav.removeAllViews();String[] names={"首页","搜索","资料库"};String[] icons={"home","search","library"};
        for(int i=0;i<3;i++){final int j=i;LinearLayout n=vertical();n.setGravity(Gravity.CENTER);
            Glyph g=new Glyph(icons[i],names[i],()->showTab(j));g.tint=i==tab?white:muted;
            n.addView(g,new LinearLayout.LayoutParams(dp(38),dp(30)));TextView t=text(names[i],10,i==tab?white:muted,i==tab);t.setGravity(Gravity.CENTER);n.addView(t,new LinearLayout.LayoutParams(-1,-2));n.setContentDescription(names[i]);n.setOnClickListener(v->showTab(j));
            nav.addView(n,new LinearLayout.LayoutParams(0,-1,1));
        }
        renderBody();
    }
    private void renderBody(){
        body.removeAllViews();
        if(tab==1){search=new EditText(this);search.setSingleLine(true);search.setTextColor(white);search.setHintTextColor(muted);search.setTextSize(16);search.setHint("歌曲、艺人或专辑");search.setPadding(dp(17),0,dp(17),0);search.setBackground(round(0x22ffffff,14));search.setText(filter);body.addView(search,new LinearLayout.LayoutParams(-1,dp(52)));space(body,14);}
        if(tab==0){
            TextView kicker=text("此刻  ·  随心听",13,muted,true);body.addView(kicker);space(body,12);
            LinearLayout feature=horizontal();feature.setGravity(Gravity.CENTER_VERTICAL);feature.setPadding(dp(14),dp(14),dp(14),dp(14));
            GradientDrawable color=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff2f534d,0xff29343f,0xff27292e});color.setCornerRadius(dp(20));feature.setBackground(color);
            Art art=new Art();art.setSeed(38);if(!library.isEmpty())loadArtwork(library.get(0),art);feature.addView(art,new LinearLayout.LayoutParams(dp(102),dp(102)));
            LinearLayout titles=vertical();titles.setPadding(dp(15),0,0,0);titles.addView(text(library.isEmpty()?"听见你的色彩":"最近加入",20,white,true));space(titles,7);
            TextView sub=text(library.isEmpty()?"选择本地音频，封面会改变播放页的光与色。":library.get(0).title+"  ·  "+library.size()+" 首",12,0xffd0ded9,false);sub.setMaxLines(3);titles.addView(sub);
            TextView action=text(library.isEmpty()?"导入音乐  →":"开始播放  →",13,white,true);space(titles,12);titles.addView(action);feature.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
            feature.setOnClickListener(v->{if(library.isEmpty())choose();else play(library,0);});body.addView(feature,new LinearLayout.LayoutParams(-1,-2));space(body,26);
        }
        LinearLayout results=vertical();count=text(tab==2?"全部音乐":"本地音乐",22,white,true);results.addView(count);space(results,14);
        body.addView(results);
        Runnable fill=()->{while(results.getChildCount()>2)results.removeViewAt(2);
            ArrayList<Song> visible=new ArrayList<>();String q=filter.toLowerCase(Locale.ROOT).trim();
            for(Song song:library)if(q.isEmpty()||(song.title+" "+song.artist+" "+song.album).toLowerCase(Locale.ROOT).contains(q))visible.add(song);
            count.setText((tab==2?"全部音乐":tab==1?"搜索结果":"本地音乐")+"  ·  "+visible.size());
            if(visible.isEmpty()){TextView empty=text(library.isEmpty()?"这里还没有音乐，点击右上角导入。":"没有符合条件的歌曲",14,muted,false);empty.setPadding(0,dp(18),0,dp(18));results.addView(empty);return;}
            for(int i=0;i<visible.size();i++){Song song=visible.get(i);int position=i;LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),0,dp(6));
                Art a=new Art();loadArtwork(song,a);row.addView(a,new LinearLayout.LayoutParams(dp(52),dp(52)));
                LinearLayout t=vertical();t.setPadding(dp(13),0,0,0);TextView name=text(song.title,16,white,true);name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);t.addView(name);space(t,5);TextView artist=text(song.artist,12,muted,false);artist.setSingleLine(true);artist.setEllipsize(TextUtils.TruncateAt.END);t.addView(artist);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
                TextView duration=text(time(song.durationMs),11,muted,false);row.addView(duration);row.setOnClickListener(v->play(visible,position));row.setContentDescription("播放 "+song.title);results.addView(row,new LinearLayout.LayoutParams(-1,dp(66)));
            }};
        if(tab==1)search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int before,int c){filter=s.toString();fill.run();}public void afterTextChanged(Editable e){}});
        fill.run();
    }

    private void choose(){if(importing)return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,201);}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req!=201||result!=RESULT_OK||data==null)return;
        ArrayList<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());}else if(data.getData()!=null)uris.add(data.getData());
        importing=true;toast("正在导入选中的音频");io.execute(()->{int ok=0;for(Uri uri:uris){try{if(importFile(uri))ok++;}catch(Exception ignored){}}
            final int n=ok;main.post(()->{if(isFinishing()||isDestroyed())return;importing=false;refreshLibrary();renderBody();toast("已导入 "+n+" 首");});});
    }
    private boolean importFile(Uri uri)throws Exception{
        String name="本地音乐", mime=getContentResolver().getType(uri);if(mime==null)mime="audio/*";
        try(Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}catch(Exception ignored){}
        File dir=new File(getFilesDir(),"ambient_local");if(!dir.isDirectory()&&!dir.mkdirs())return false;
        File tmp=File.createTempFile("import-",".audio",dir);
        boolean committed=false;
        try{
            try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){if(in==null)return false;byte[] buffer=new byte[65536];int read;long total=0;while((read=in.read(buffer))!=-1){total+=read;if(total>512L*1024*1024)throw new IOException("file too large");out.write(buffer,0,read);}}
            if(tmp.length()==0)return false;
            String title=name.replaceFirst("\\.[^./]+$",""),artist="本地音频",album="";long duration=0;
            MediaMetadataRetriever mmr=new MediaMetadataRetriever();try{mmr.setDataSource(tmp.getAbsolutePath());title=prefer(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),title);artist=prefer(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),artist);album=prefer(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),album);duration=Long.parseLong(prefer(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION),"0"));}finally{try{mmr.release();}catch(Exception ignored){}}
            if(duration<=0)return false;
            Song s=new Song("local",uri.toString(),title,artist,album,"",duration);
            if(store.contains(s))return false;
            store.putLocalCopy(s,tmp,mime);committed=store.contains(s);return committed;
        }finally{if(!committed)tmp.delete();}
    }
    private static String prefer(String a,String b){return a==null||a.trim().isEmpty()?b:a;}
    private void play(List<Song> queue,int index){
        if(player==null){toast("播放器正在连接，请稍后");return;}ArrayList<Song> safe=new ArrayList<>();
        for(Song s:queue)if(store.contains(s)&&"local".equals(s.source))safe.add(s);
        if(index<0||index>=queue.size()||!safe.contains(queue.get(index))){toast("本地文件不存在，请重新导入");return;}
        if(!started){started=true;startForegroundService(new Intent(this,PlaybackService.class));}
        player.playQueue(safe,safe.indexOf(queue.get(index)));
    }
    private void loadArtwork(Song song,Art art){art.setSeed(song.key().hashCode());art.key=song.key();Bitmap cached=artworkCache.get(art.key);if(cached!=null){art.setBitmap(cached);return;}
        final String key=art.key;io.execute(()->{Bitmap bitmap=readArt(song);if(bitmap!=null)artworkCache.put(key,bitmap);main.post(()->{if(key.equals(art.key)&&!isDestroyed())art.setBitmap(bitmap);});});
    }
    private Bitmap readArt(Song song){OfflineStore.Record r=store.get(song);if(r==null)return null;MediaMetadataRetriever m=new MediaMetadataRetriever();try{m.setDataSource(r.path);byte[] bytes=m.getEmbeddedPicture();if(bytes==null)return null;BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);int sample=1;while(Math.max(opts.outWidth,opts.outHeight)/sample>768)sample*=2;opts.inJustDecodeBounds=false;opts.inSampleSize=sample;return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);}catch(Exception ex){return null;}finally{try{m.release();}catch(Exception ignored){}}}
    private AmbientPalette palette(Bitmap b,int seed){if(b==null)return AmbientPalette.fromPixels(null,seed);Bitmap small=Bitmap.createScaledBitmap(b,24,24,true);int[] pixels=new int[576];small.getPixels(pixels,0,24,0,0,24,24);if(small!=b)small.recycle();return AmbientPalette.fromPixels(pixels,seed);}

    @Override public void onPlaybackChanged(PlaybackSnapshot s){
        if(Looper.myLooper()!=Looper.getMainLooper()){main.post(()->onPlaybackChanged(s));return;}if(isDestroyed())return;last=s;hero.update(s);
        if(s.song!=null&&!s.song.key().equals(artKey)){
            final Song song=s.song;final String key=song.key();artKey=key;hero.cover.setSeed(key.hashCode());ambient.setPalette(AmbientPalette.fromPixels(null,key.hashCode()));
            io.execute(()->{Bitmap b=artworkCache.get(key);if(b==null)b=readArt(song);if(b!=null)artworkCache.put(key,b);final Bitmap result=b;AmbientPalette colors=palette(result,key.hashCode());
                main.post(()->{if(!isDestroyed()&&key.equals(artKey)){hero.cover.setBitmap(result);ambient.setPalette(colors);if(player!=null&&result!=null)player.setArtwork(result);}});});
        }
    }
    private void setDetail(boolean open){detail=open;hero.animateTo(open?1:0);}
    @Override public void onBackPressed(){if(detail)setDetail(false);else if(tab!=0)showTab(0);else super.onBackPressed();}
    @Override protected void onResume(){super.onResume();foreground=true;if(ambient!=null)ambient.setActive(true);}
    @Override protected void onPause(){foreground=false;if(ambient!=null)ambient.setActive(false);super.onPause();}
    @Override protected void onDestroy(){io.shutdownNow();if(player!=null)player.clearListener(this);if(bound)unbindService(connection);if(hero!=null&&hero.anim!=null)hero.anim.cancel();super.onDestroy();}

    private final class Art extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);Bitmap bitmap;String key="";int seed=38;final Path clip=new Path();final RectF rect=new RectF();
        Art(){super(AmbientActivity.this);}
        void setSeed(int s){seed=s;bitmap=null;invalidate();}
        void setBitmap(Bitmap b){bitmap=b;invalidate();}
        @Override protected void onDraw(Canvas c){float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;clip.reset();rect.set(0,0,w,h);float radius=Math.min(dp(18),w*.15f);clip.addRoundRect(rect,radius,radius,Path.Direction.CW);int saved=c.save();c.clipPath(clip);
            if(bitmap!=null){float scale=Math.max(w/bitmap.getWidth(),h/bitmap.getHeight()),bw=bitmap.getWidth()*scale,bh=bitmap.getHeight()*scale;rect.set((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2);c.drawBitmap(bitmap,null,rect,paint);}else{
                int[] colors=AmbientPalette.fromPixels(null,seed).colors;paint.setShader(new LinearGradient(0,0,w,h,colors,null,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,paint);paint.setShader(null);
                for(int i=0;i<4;i++){paint.setColor((colors[(i+1)%3]&0xffffff)|0x6a000000);c.drawOval(-.34f*w+i*.18f*w,.1f*h+i*.11f*h,.85f*w+i*.18f*w,1.1f*h+i*.11f*h,paint);}
                paint.setColor(0x99ffffff);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,w*.012f));Path wave=new Path();wave.moveTo(.19f*w,.65f*h);wave.cubicTo(.42f*w,.2f*h,.58f*w,.85f*h,.83f*w,.39f*h);c.drawPath(wave,paint);paint.setStyle(Paint.Style.FILL);
            }c.restoreToCount(saved);}
    }
    private final class Glyph extends View {
        String type;int tint=white;boolean playing;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final Path path=new Path();
        Glyph(String type,String desc,Runnable action){super(AmbientActivity.this);this.type=type;setContentDescription(desc);setClickable(true);setFocusable(true);setOnClickListener(v->{performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);action.run();});}
        @Override protected void onDraw(Canvas c){float size=Math.min(getWidth(),getHeight())*.62f;int saved=c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24,size/24);p.setColor(tint);p.setStrokeWidth(1.9f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);path.reset();
            switch(type){
                case "home":path.moveTo(3,11);path.lineTo(12,3.5f);path.lineTo(21,11);path.lineTo(21,20);path.lineTo(15,20);path.lineTo(15,14);path.lineTo(9,14);path.lineTo(9,20);path.lineTo(3,20);path.close();c.drawPath(path,p);break;
                case "search":c.drawCircle(10.5f,10.5f,6.5f,p);c.drawLine(15.5f,15.5f,21,21,p);break;
                case "library":c.drawLine(5,4,5,20,p);c.drawLine(10.5f,4,10.5f,20,p);c.drawLine(15,5,20,19,p);break;
                case "add":c.drawLine(12,4,12,20,p);c.drawLine(4,12,20,12,p);break;
                case "close":path.moveTo(5,9);path.lineTo(12,16);path.lineTo(19,9);c.drawPath(path,p);break;
                case "play":p.setStyle(Paint.Style.FILL);if(playing){c.drawRoundRect(5,4,9.5f,20,1.4f,1.4f,p);c.drawRoundRect(14.5f,4,19,20,1.4f,1.4f,p);}else{path.moveTo(6,3);path.lineTo(21,12);path.lineTo(6,21);path.close();c.drawPath(path,p);}break;
                case "prev":case "next":if(type.equals("prev")){c.translate(24,0);c.scale(-1,1);}p.setStyle(Paint.Style.FILL);path.moveTo(4,4);path.lineTo(18,12);path.lineTo(4,20);path.close();c.drawPath(path,p);c.drawRoundRect(19,4,21,20,1,1,p);break;
                case "queue":for(int i=0;i<3;i++){c.drawLine(4,6+i*6,20,6+i*6,p);}break;
                case "mode":path.moveTo(3,7);path.lineTo(19,7);path.lineTo(16,4);path.moveTo(21,17);path.lineTo(5,17);path.lineTo(8,20);c.drawPath(path,p);break;
                default:c.drawCircle(12,12,7,p);
            }c.restoreToCount(saved);}
    }

    /** The same cover, title, artist and white play glyph survive every frame and reversal. */
    private final class Hero extends ViewGroup{
        final Art cover=new Art();final TextView title=text("尚未播放",24,white,true),artist=text("选择音乐",15,muted,false);
        final Glyph play=new Glyph("play","播放或暂停",()->{if(player!=null&&last!=null&&last.song!=null)player.toggle();else if(!library.isEmpty())play(library,0);else choose();});
        final Glyph close=new Glyph("close","收起播放详情",()->setDetail(false));
        final Glyph prev=new Glyph("prev","上一首",()->{if(player!=null)player.previous();}),next=new Glyph("next","下一首",()->{if(player!=null)player.next();});
        final Glyph queue=new Glyph("queue","播放队列",()->showQueue()),mode=new Glyph("mode","切换播放顺序",()->{if(player!=null){int m=player.cyclePlayMode();toast(m==0?"顺序播放":m==1?"随机播放":"单曲循环");}});
        final SeekBar seek=new SeekBar(AmbientActivity.this);final TextView start=text("0:00",11,muted,false),end=text("0:00",11,muted,false),status=text("",12,0xffd7e9df,false),eyebrow=text("正在播放",11,0xffd7e9df,true);
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float fraction=0,downY;ValueAnimator anim;boolean dragging;
        Hero(){super(AmbientActivity.this);setWillNotDraw(false);setClipChildren(false);setClipToPadding(false);
            title.setSingleLine(true);title.setEllipsize(TextUtils.TruncateAt.END);artist.setSingleLine(true);artist.setEllipsize(TextUtils.TruncateAt.END);title.setPivotX(0);title.setPivotY(0);artist.setPivotX(0);artist.setPivotY(0);eyebrow.setGravity(Gravity.CENTER);eyebrow.setLetterSpacing(.15f);
            for(View v:new View[]{cover,title,artist,play,close,prev,next,queue,mode,seek,start,end,status,eyebrow})addView(v);
            cover.setContentDescription("打开播放详情");cover.setOnClickListener(v->setDetail(!detail));title.setOnClickListener(v->setDetail(!detail));artist.setOnClickListener(v->setDetail(!detail));
            seek.setMax(1000);seek.setProgressTintList(android.content.res.ColorStateList.valueOf(white));seek.setThumbTintList(android.content.res.ColorStateList.valueOf(white));seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int v,boolean from){if(from&&last!=null)start.setText(time(last.durationMs*v/1000));}public void onStartTrackingTouch(SeekBar s){dragSeek=true;}public void onStopTrackingTouch(SeekBar s){if(player!=null&&last!=null)player.seekTo(last.durationMs*s.getProgress()/1000);dragSeek=false;}});
            update(null);setClickable(false);
        }
        void update(PlaybackSnapshot s){if(s==null||s.song==null){if(!title.getText().toString().equals("尚未播放"))title.setText("尚未播放");artist.setText("选择音乐");}else{if(!title.getText().toString().equals(s.song.title))title.setText(s.song.title);if(!artist.getText().toString().equals(s.song.artist))artist.setText(s.song.artist);}
            play.playing=s!=null&&s.playing;play.invalidate();
            if(s!=null&&!dragSeek){seek.setProgress(s.durationMs>0?(int)Math.min(1000,s.positionMs*1000/s.durationMs):0);start.setText(time(s.positionMs));end.setText(time(s.durationMs));}
            String state=s!=null&&s.error!=null&&!s.error.trim().isEmpty()?"播放失败，请检查本地文件":player!=null&&player.isPreparing()?"正在准备":s!=null&&s.playing?"本地音频  ·  原生播放引擎":"";
            if(!status.getText().toString().equals(state))status.setText(state);
        }
        void animateTo(float target){if(anim!=null)anim.cancel();if(!ValueAnimator.areAnimatorsEnabled()){apply(target);return;}anim=ValueAnimator.ofFloat(fraction,target);anim.setDuration(Math.max(100,Math.round(480*Math.abs(target-fraction))));anim.setInterpolator(new PathInterpolator(.2f,.8f,.2f,1));anim.addUpdateListener(a->apply((float)a.getAnimatedValue()));anim.start();}
        void apply(float f){fraction=Math.max(0,Math.min(1,f));ambient.setStrength(fraction);content.setAlpha(1-fraction);content.setImportantForAccessibility(fraction>.5?IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:IMPORTANT_FOR_ACCESSIBILITY_AUTO);requestLayout();invalidate();}
        @Override protected void onMeasure(int wm,int hm){int w=MeasureSpec.getSize(wm),h=MeasureSpec.getSize(hm);setMeasuredDimension(w,h);for(View v:new View[]{cover,title,artist,play,close,prev,next,queue,mode,seek,start,end,status,eyebrow})v.measure(MeasureSpec.makeMeasureSpec(1,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(1,MeasureSpec.EXACTLY));}
        int lerp(int a,int b){return Math.round(a+(b-a)*fraction);}
        void at(View v,int x,int y,int w,int h){w=Math.max(1,w);h=Math.max(1,h);v.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));v.layout(x,y,x+w,y+h);}
        void extra(View v,int x,int y,int w,int h){float alpha=Math.max(0,Math.min(1,(fraction-.28f)/.72f));v.setAlpha(alpha);v.setVisibility(fraction>.01f?VISIBLE:INVISIBLE);v.setEnabled(fraction>.95f);v.setImportantForAccessibility(fraction>.95f?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);at(v,x,y,w,h);}
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){int w=getWidth(),h=getHeight(),margin=dp(22),miniY=h-dp(130),miniArt=dp(49);int fullArt=Math.max(dp(104),Math.min(w-dp(52),h-dp(384)));int ax=(w-fullArt)/2,ay=dp(70);int textY=ay+fullArt+dp(27),smallX=margin+miniArt+dp(16),smallW=Math.max(dp(60),w-smallX-dp(80));
            int artSize=lerp(miniArt,fullArt);at(cover,lerp(margin+dp(9),ax),lerp(miniY+dp(8),ay),artSize,artSize);
            int tx=lerp(smallX,margin),ty=lerp(miniY+dp(10),textY),tw=lerp(smallW,w-2*margin);
            title.setTextSize(15+9*fraction);at(title,tx,ty,tw,dp(36));artist.setTextSize(11+4*fraction);at(artist,tx,lerp(miniY+dp(34),textY+dp(37)),tw,dp(24));
            int controlY=Math.min(h-dp(132),textY+dp(135));int button=lerp(dp(48),dp(78));at(play,lerp(w-margin-dp(53),(w-button)/2),lerp(miniY+dp(8),controlY),button,button);
            extra(close,margin,dp(8),dp(48),dp(48));extra(eyebrow,w/2-dp(88),dp(26),dp(176),dp(20));extra(seek,margin-dp(7),textY+dp(78),w-2*margin+dp(14),dp(38));extra(start,margin,textY+dp(112),dp(64),dp(20));extra(end,w-margin-dp(64),textY+dp(112),dp(64),dp(20));end.setGravity(Gravity.RIGHT);
            extra(prev,w/2-dp(113),controlY+dp(9),dp(61),dp(61));extra(next,w/2+dp(52),controlY+dp(9),dp(61),dp(61));extra(mode,margin,Math.min(h-dp(52),controlY+dp(86)),dp(44),dp(44));extra(queue,w-margin-dp(44),Math.min(h-dp(52),controlY+dp(86)),dp(44),dp(44));status.setGravity(Gravity.CENTER);extra(status,margin,Math.min(h-dp(25),controlY+dp(106)),w-2*margin,dp(22));}
        @Override protected void onDraw(Canvas c){int w=getWidth(),h=getHeight();float opacity=1-fraction;if(opacity>.005){p.setColor((Math.round(226*opacity)<<24)|0x263a38);c.drawRoundRect(dp(22),h-dp(130),w-dp(22),h-dp(65),dp(14),dp(14),p);if(last!=null&&last.durationMs>0){p.setColor((Math.round(180*opacity)<<24)|0xd3f4e1);float f=Math.min(1,last.positionMs/(float)last.durationMs);c.drawRoundRect(dp(32),h-dp(68),dp(32)+(w-dp(64))*f,h-dp(66),dp(1),dp(1),p);}}}
        @Override public boolean dispatchTouchEvent(MotionEvent event){if(fraction<.02f&&(event.getY()<getHeight()-dp(130)||event.getY()>getHeight()-dp(65)))return false;return super.dispatchTouchEvent(event);}
        @Override public boolean onInterceptTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downY=e.getY();dragging=false;}if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&detail&&downY<dp(68)&&e.getY()-downY>dp(9)){dragging=true;if(anim!=null)anim.cancel();return true;}return dragging;}
        @Override public boolean onTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downY=e.getY();return fraction>.02f||e.getY()>=getHeight()-dp(130);}if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&detail&&downY<dp(68)){dragging=true;apply(1-Math.max(0,e.getY()-downY)/(getHeight()*.65f));return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){if(dragging){dragging=false;setDetail(fraction>.65f);}else if(!detail)setDetail(true);return true;}if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){dragging=false;animateTo(detail?1:0);return true;}return true;}
    }
    private void showQueue(){if(player==null)return;List<Song> list=player.queueSnapshot();if(list.isEmpty()){toast("还没有播放队列");return;}String[] names=new String[list.size()];for(int i=0;i<names.length;i++)names[i]=list.get(i).title+"  ·  "+list.get(i).artist;new android.app.AlertDialog.Builder(this).setTitle("播放队列").setItems(names,(d,i)->player.playAt(i)).setNegativeButton("关闭",null).show();}
}

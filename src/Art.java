package local.onechime.wx;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.util.AtomicFile;
import android.util.LruCache;
import java.io.*;
import java.util.concurrent.*;

final class Art {
    static final String SHARED="shared";
    static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(20*1024*1024) {
        @Override protected int sizeOf(String key,Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    private static String key(String id,boolean face) {
        if (id==null || !id.matches("shared|[0-9a-f-]{36}")) id=SHARED;
        return "cover-"+id+(face?"-face":"-wall")+".jpg";
    }
    private static AtomicFile file(Context c,String id,boolean face) {
        return new AtomicFile(new File(c.getFilesDir(),key(id,face)));
    }
    static boolean custom(Context c,String id,boolean face) {
        return file(c,id,face).getBaseFile().isFile();
    }
    static void reset(Context c,String id,boolean face) {
        file(c,id,face).delete();
        cache.remove(key(id,face));
    }
    static void save(Context c,String id,boolean face,Uri uri) throws IOException {
        if (uri==null || !"content".equals(uri.getScheme())) throw new IOException("Invalid photo");
        Bitmap result;
        try {
            result=decode(ImageDecoder.createSource(c.getContentResolver(),uri),face);
        } catch (IOException|RuntimeException first) {
            // Some gallery providers can only stream their data. Bound the fallback allocation.
            try (InputStream in=c.getContentResolver().openInputStream(uri)) {
                if (in==null) throw new IOException("Cannot open picture",first);
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] chunk=new byte[16384];
                int n;
                while ((n=in.read(chunk))!=-1) {
                    if (bytes.size()+n>16*1024*1024) throw new IOException("Image stream too large");
                    bytes.write(chunk,0,n);
                }
                result=decode(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes.toByteArray())),face);
            }
        }
        store(c,id,face,result);
    }
    private static Bitmap decode(ImageDecoder.Source source,boolean face) throws IOException {
        return ImageDecoder.decodeBitmap(source,(decoder,info,src)->{
            int w=info.getSize().getWidth(), h=info.getSize().getHeight();
            float scale=Math.min(1f,(face?1024f:2560f)/Math.max(w,h));
            decoder.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }
    static void store(Context c,String id,boolean face,Bitmap image) throws IOException {
        AtomicFile disk=file(c,id,face);
        FileOutputStream stream=disk.startWrite();
        try {
            if (!image.compress(Bitmap.CompressFormat.JPEG,92,stream)) throw new IOException("Encode failed");
            disk.finishWrite(stream);
        } catch (IOException|RuntimeException e) {
            disk.failWrite(stream);
            throw e;
        }
        cache.remove(key(id,face));
    }
    static void prepare(Context c,String id) {
        worker.execute(()->{
            safeRead(c,id,false);
            safeRead(c,id,true);
        });
    }
    static Bitmap cached(Context c,String id,boolean face) {
        Bitmap b=cache.get(key(id,face));
        if (b==null && !custom(c,id,face)) b=cache.get(key(SHARED,face));
        return b;
    }
    static Bitmap safeRead(Context c,String id,boolean face) {
        try {
            Bitmap bitmap=read(c,id,face);
            if (bitmap!=null) return bitmap;
        } catch (RuntimeException|OutOfMemoryError ignored) {}
        Trace.event(c,face?"头像读取失败，尝试内置图片":"背景读取失败，尝试内置图片");
        try {
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inSampleSize=face?4:2;
            return BitmapFactory.decodeResource(c.getResources(),face?R.drawable.kitten:R.drawable.lake,options);
        } catch (RuntimeException|OutOfMemoryError e) { return null; }
    }
    static Bitmap read(Context c,String id,boolean face) {
        String name=key(id,face);
        Bitmap result=cache.get(name);
        if (result!=null) return result;
        if (custom(c,id,face)) {
            try (InputStream stream=file(c,id,face).openRead()) {
                result=BitmapFactory.decodeStream(stream);
            } catch (IOException ignored) {}
        }
        if (result==null) {
            if (!SHARED.equals(id)) return read(c,SHARED,face);
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inSampleSize=face?2:1;
            result=BitmapFactory.decodeResource(c.getResources(),face?R.drawable.kitten:R.drawable.lake,opts);
        }
        if (result!=null) cache.put(name,result);
        return result;
    }
}

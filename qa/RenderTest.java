package local.onechime.wx;
import android.graphics.*;
import android.content.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.database.Cursor;
import org.robolectric.shadows.ShadowContentResolver;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderTest {
    private void page(android.app.Activity activity,String name,int height) throws Exception {
        android.view.View v=activity.getWindow().getDecorView();
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(390,android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height,android.view.View.MeasureSpec.EXACTLY));
        v.layout(0,0,390,height);
        Bitmap frame=Bitmap.createBitmap(390,height,Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(frame));
        try (OutputStream out=new FileOutputStream(name+".png")) {
            assertTrue(frame.compress(Bitmap.CompressFormat.PNG,100,out));
        }
    }
    @Test public void homeSetupAndTools() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        org.robolectric.shadows.ShadowBuild.setManufacturer("HUAWEI");
        new Options(app).p.edit().clear().putBoolean("accessSeen",true).apply();
        try (org.robolectric.android.controller.ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()) {
            page(c.get(),"home",1250);
        }
        try (org.robolectric.android.controller.ActivityController<Access> c=Robolectric.buildActivity(
            Access.class,new Intent(app,Access.class).putExtra("intro",true)).setup()) {
            page(c.get(),"access",1650);
            android.widget.LinearLayout root=(android.widget.LinearLayout)((android.widget.ScrollView)
                ((android.view.ViewGroup)c.get().findViewById(android.R.id.content)).getChildAt(0)).getChildAt(0);
            android.widget.LinearLayout overview=(android.widget.LinearLayout)root.getChildAt(0);
            android.widget.LinearLayout lock=(android.widget.LinearLayout)overview.getChildAt(3);
            lock.getChildAt(lock.getChildCount()-1).performClick();
            page(c.get(),"popup",790);
        }
        try (org.robolectric.android.controller.ActivityController<Access> c=Robolectric.buildActivity(Access.class).setup()) {
            page(c.get(),"saver",1740);
        }
        try (org.robolectric.android.controller.ActivityController<Diagnostics> c=Robolectric.buildActivity(Diagnostics.class).setup()) {
            page(c.get(),"tools",1210);
        }
    }
    @Test public void photoPickerAndStudio() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        File selected=new File(app.getCacheDir(),"picked.png");
        try (InputStream src=app.getResources().openRawResource(R.drawable.kitten);
            FileOutputStream out=new FileOutputStream(selected)) {
            byte[] buf=new byte[8192];
            int n;
            while ((n=src.read(buf))!=-1) out.write(buf,0,n);
        }
        ShadowContentResolver.registerProviderInternal("local.onechime.test",new ContentProvider(){
            public boolean onCreate(){return true;}
            public String getType(Uri uri){return "image/png";}
            public Uri insert(Uri uri,ContentValues v){return null;}
            public Cursor query(Uri uri,String[] p,String s,String[] a,String sort){return null;}
            public int update(Uri uri,ContentValues v,String s,String[] a){return 0;}
            public int delete(Uri uri,String s,String[] a){return 0;}
            @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
                return ParcelFileDescriptor.open(selected,ParcelFileDescriptor.MODE_READ_ONLY);
            }
        });
        try (org.robolectric.android.controller.ActivityController<Studio> ctrl=Robolectric.buildActivity(Studio.class).setup()) {
            Studio studio=ctrl.get();
            Art.worker.submit(()->{}).get(15,java.util.concurrent.TimeUnit.SECONDS);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            android.view.View v=studio.getWindow().getDecorView();
            int w=android.view.View.MeasureSpec.makeMeasureSpec(400,android.view.View.MeasureSpec.EXACTLY);
            int h=android.view.View.MeasureSpec.makeMeasureSpec(1040,android.view.View.MeasureSpec.EXACTLY);
            v.measure(w,h);
            v.layout(0,0,400,1040);
            Bitmap frame=Bitmap.createBitmap(400,1040,Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(frame));
            try (OutputStream out=new FileOutputStream("studio.png")) {
                assertTrue(frame.compress(Bitmap.CompressFormat.PNG,100,out));
            }
            Intent result=new Intent().setData(Uri.parse("content://local.onechime.test/picked"));
            Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(result.getData(),()->{
                try { return new FileInputStream(selected); }
                catch (IOException e) { throw new IllegalStateException(e); }
            });
            studio.onActivityResult(Studio.BACKGROUND,android.app.Activity.RESULT_OK,result);
            Art.worker.submit(()->{}).get(15,java.util.concurrent.TimeUnit.SECONDS);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue("Studio did not commit background",Art.custom(app,Art.SHARED,false));
            Bitmap imported=Art.read(app,Art.SHARED,false);
            assertEquals(imported.getWidth(),imported.getHeight());
            assertTrue(imported.getWidth()>400);
            studio.onActivityResult(Studio.AVATAR,android.app.Activity.RESULT_OK,result);
            Art.worker.submit(()->{}).get(15,java.util.concurrent.TimeUnit.SECONDS);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue(Art.custom(app,Art.SHARED,true));
            assertTrue(Art.read(app,Art.SHARED,true).getWidth()<=1024);
            Art.reset(app,Art.SHARED,true);
            Art.reset(app,Art.SHARED,false);
            Bitmap lake=Art.read(app,Art.SHARED,false);
            assertTrue(lake.getHeight()>lake.getWidth());
        }
    }
    @Test public void drawDefaultPage() throws Exception {
        try (org.robolectric.android.controller.ActivityController<Cover> ctrl=Robolectric.buildActivity(
            Cover.class,Cover.preview(RuntimeEnvironment.getApplication(),-1)).setup()) {
            Art.worker.submit(()->{}).get(15,java.util.concurrent.TimeUnit.SECONDS);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Scene v=(Scene)((android.view.ViewGroup)ctrl.get().findViewById(android.R.id.content)).getChildAt(0);
            v.layout(0,0,540,1200);
            Bitmap frame=Bitmap.createBitmap(540,1200,Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(frame));
            assertNotEquals(frame.getPixel(23,31),frame.getPixel(270,530));
            try (OutputStream out=new FileOutputStream("preview.png")) {
                assertTrue(frame.compress(Bitmap.CompressFormat.PNG,100,out));
            }
        }
    }
}

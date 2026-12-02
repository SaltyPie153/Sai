package app.sai.fasting.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;

public class Capture extends Instrumentation {
    private Throwable failure;
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private TextView text(View v, String value) {
        if (v instanceof TextView && value.contentEquals(((TextView)v).getText())) return (TextView)v;
        if (v instanceof ViewGroup) for (int i=0; i<((ViewGroup)v).getChildCount(); i++) {
            TextView found=text(((ViewGroup)v).getChildAt(i),value);
            if (found!=null) return found;
        }
        return null;
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            Intent intent=new Intent().setClassName("app.sai.fasting","app.sai.fasting.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Activity activity=startActivitySync(intent);
            waitForIdleSync();
            runOnMainSync(()->{
                try {
                    View decor=activity.getWindow().getDecorView();
                    TextView routine=text(decor,"나의 루틴");
                    if (routine==null || !routine.getGlobalVisibleRect(new Rect()))
                        throw new AssertionError("Routine picker is outside the initial phone viewport");
                    Rect viewport=new Rect();
                    activity.findViewById(android.R.id.content).getGlobalVisibleRect(viewport);
                    Bitmap bitmap=Bitmap.createBitmap(decor.getWidth(),decor.getHeight(),Bitmap.Config.ARGB_8888);
                    decor.draw(new Canvas(bitmap));
                    try(FileOutputStream out=new FileOutputStream(new File(activity.getFilesDir(),"sai-preview.png"))) {
                        bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
                    }
                } catch(Throwable e) { failure=e; }
            });
            if(failure!=null) throw new AssertionError(failure);
            result.putString("result","Native view rendered; routine picker visible");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable e) {
            result.putString("error",e.toString()); finish(Activity.RESULT_CANCELED,result);
        }
    }
}

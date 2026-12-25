package com.vanipy.kapan;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.RemoteViews;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Draws the countdown notification's body to a PNG. The number is the whole point of the
 * layout, and only the picture says whether it is actually the largest thing on the row,
 * legible and not clipped.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NotificationRenderTest {

    private void render(View view, File out, int width) throws Exception {
        view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = Math.max(view.getMeasuredHeight(), 120);
        view.layout(0, 0, width, h);
        Bitmap bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(android.graphics.Color.WHITE);
        view.draw(canvas);
        out.getParentFile().mkdirs();
        try (FileOutputStream stream = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
    }

    @Test
    public void rendersTheTickingBody() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        RemoteViews views = Countdown.body(ctx, now, now + 2 * 3_600_000L + 36 * 60_000L,
                "Hexed", "wed, 25 nov · 12:00 wib · going");
        File out = new File("build/outputs/ui/notification-countdown.png");
        render(views.apply(ctx, null), out, 900);
        if (out.length() < 5000) throw new AssertionError("render produced no image");
    }

    @Test
    public void rendersTheDaysAwayBody() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        RemoteViews views = Countdown.body(ctx, now, now + 3L * 24 * 3_600_000L + 4 * 3_600_000L,
                "Seminar", "fri, 27 mar · 19:00 wib · hosting");
        File out = new File("build/outputs/ui/notification-countdown-days.png");
        render(views.apply(ctx, null), out, 900);
        if (out.length() < 5000) throw new AssertionError("render produced no image");
    }
}

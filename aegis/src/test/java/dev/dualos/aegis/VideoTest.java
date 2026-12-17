package dev.dualos.aegis;

import android.view.View;
import android.webkit.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class VideoTest {
    @Test public void fullscreenAndFocus(){
        var controller=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url","https://one.example/")).setup();
        var a=controller.get();
        var web=(WebView)a.findViewById(R.id.browser_view);
        var client=web.getWebChromeClient();
        View view=new View(a);
        int[] calls={0};
        int before=a.getRequestedOrientation();
        client.onShowCustomView(view,()->calls[0]++);
        assertEquals(6,a.getRequestedOrientation());
        assertTrue(view.getKeepScreenOn());
        client.onShowCustomView(new View(a),()->calls[0]++);
        assertEquals(1,calls[0]);
        a.onBackPressed();
        assertEquals(before,a.getRequestedOrientation());
        assertFalse(a.returning());
        assertNull(view.getParent());
        assertFalse(view.getKeepScreenOn());
        client.onHideCustomView();
        assertEquals(2,calls[0]);
        client.onShowCustomView(view,()->calls[0]++);
        web.setKeepScreenOn(true);
        a.openTab("https://two.example/",null);
        assertFalse(web.getKeepScreenOn());
        assertEquals(3,calls[0]);
        client.onShowCustomView(view,()->calls[0]++);
        assertEquals(4,calls[0]);
        assertNull(view.getParent());
        WebView second=a.findViewById(R.id.browser_view);
        second.getWebChromeClient().onShowCustomView(view,()->calls[0]++);
        controller.pause();
        assertNull(view.getParent());
        assertEquals(5,calls[0]);
        controller.stop().destroy();
    }
}

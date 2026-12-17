package dev.dualos.aegis;

import android.content.Intent;
import android.view.*;
import android.webkit.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class PrivacyTest {
    @Test public void privateUrlOnlyConsumedOnce(){
        Intent intent=new Intent();
        BrowserPrivacy.put(intent,"https://example.org/private");
        assertFalse(intent.hasExtra("url"));
        assertEquals("https://example.org/private",BrowserPrivacy.take(intent));
        assertNull(BrowserPrivacy.take(intent));
    }
    @Test public void lockStaysClosedWithoutAuthentication(){
        var prefs=RuntimeEnvironment.getApplication().getSharedPreferences("browser",0);
        prefs.edit().putBoolean("lock",true).apply();
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        var a=controller.get();
        assertTrue(a.guard.blocked());
        assertEquals(View.INVISIBLE,a.findViewById(android.R.id.content).getVisibility());
        assertTrue((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        controller.pause().stop().restart().start().resume();
        assertTrue(a.guard.blocked());
        assertEquals(View.INVISIBLE,a.findViewById(android.R.id.content).getVisibility());
        controller.pause().stop().destroy();
        prefs.edit().clear().apply();
    }
    @Test public void popupAndExpiredClick(){
        var c=Robolectric.buildActivity(BrowserActivity.class,new Intent().putExtra("url","https://one.example/")).setup();
        WebView web=c.get().findViewById(R.id.browser_view);
        assertFalse(web.getWebChromeClient().onCreateWindow(web,false,true,null));
        assertFalse(web.getWebChromeClient().onCreateWindow(web,false,false,null));
        var policy=new BrowserPolicy();
        policy.clicked("https://one.example/file",10);
        assertFalse(policy.consume("https://one.example/file",3011));
        c.pause().stop().destroy();
    }
}

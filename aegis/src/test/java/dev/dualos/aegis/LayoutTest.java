package dev.dualos.aegis;

import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="ko-rKR-w320dp-h640dp-mdpi")
public class LayoutTest {
    @Test @Config(qualifiers="ko-rKR-w640dp-h320dp-land-mdpi")
    public void landscapeBrowserHeaderAndTabsFit(){
        var a=Robolectric.buildActivity(BrowserActivity.class,new android.content.Intent().putExtra("url","https://one.example")).setup().get();
        for(int i=0;i<8;i++)a.openTab("https://tab"+i+".example",null);
        assertEquals(6,a.tabCount());
        ViewGroup root=a.findViewById(android.R.id.content);
        root.measure(View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY));
        root.layout(0,0,640,320);
        var ui=new InterfaceTest();
        Rect brand=new Rect(),address=new Rect(),page=new Rect();
        assertTrue(ui.find(root,"BlackShield").getGlobalVisibleRect(brand));
        assertTrue(ui.control(root,"주소 변경").getGlobalVisibleRect(address));
        View web=root.findViewById(R.id.browser_view);
        String sizes=brand+" "+address+" web "+web.getWidth()+"x"+web.getHeight()+" top "+web.getTop()+" parent "+((View)web.getParent()).getHeight();
        assertEquals(View.VISIBLE,web.getVisibility());
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,web.getLayoutParams().height);
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,web.getLayoutParams().width);
        assertTrue(sizes,((View)web.getParent()).getGlobalVisibleRect(page));
        assertTrue(sizes+" "+page,brand.bottom<=address.top&&address.bottom<=page.top&&page.height()>=160);
        a.closeAll();
    }
    @Test public void homeCardsFitPhone(){checkCards(320);}
    @Test @Config(qualifiers="ko-rKR-w800dp-h1024dp-mdpi")
    public void homeCardsFitTablet(){checkCards(800);}
    private void checkCards(int width){
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        ViewGroup root=a.findViewById(android.R.id.content);
        assertEquals(width,a.getResources().getDisplayMetrics().widthPixels);
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,640);
        Rect[] bounds=new Rect[4];int i=0;
        for(String name:new String[]{"격리함","저장한 사이트","다운로드 링크","브라우저"}){
            View title=new InterfaceTest().find(root,name);
            ViewGroup card=(ViewGroup)title.getParent();
            assertEquals(a.d(42),card.getChildAt(0).getHeight());
            assertTrue(title.getGlobalVisibleRect(new Rect()));
            assertTrue(card.isClickable());
            assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT,card.getLayoutParams().height);
            Rect r=new Rect();assertTrue(name,card.getGlobalVisibleRect(r));
            assertTrue(name+" "+r,r.width()>=(width-52)/2&&r.height()>=132);
            assertTrue(name+" "+r,r.bottom<=480);
            bounds[i++]=r;
        }
        assertEquals(bounds[0].top,bounds[1].top);
        assertEquals(bounds[2].top,bounds[3].top);
        assertEquals(bounds[0].left,bounds[2].left);
        assertEquals(bounds[1].right,bounds[3].right);
        assertTrue(bounds[0].right<bounds[1].left);
        assertTrue(bounds[0].bottom<bounds[2].top);
        var send=new InterfaceTest().control(root,"주소 보내기");
        assertEquals(48,send.getWidth());
        var input=((ViewGroup)send.getParent()).getChildAt(1);
        assertEquals((width-96)*.8,input.getWidth(),1);
    }
    @Test public void actionsAndNavigationFitNarrowScreen(){
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        for(String page:new String[]{"vault","settings","lab"}){
            a.go(page,"");ViewGroup root=a.findViewById(android.R.id.content);
            root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));
            root.layout(0,0,320,640);
            View primary=page.equals("vault")?new InterfaceTest().control(root,"주소 보내기"):
                page.equals("settings")?new InterfaceTest().find(root,"라이트 모드"):
                (View)new InterfaceTest().find(root,"혼합 ZIP 검사").getParent();
            Rect rect=new Rect();assertTrue(primary.getGlobalVisibleRect(rect));assertTrue(rect.height()>=48);
            assertTrue(rect.left>=0&&rect.right<=320);
            LinearLayout frame=(LinearLayout)root.getChildAt(0);View nav=frame.getChildAt(frame.getChildCount()-1);
            assertTrue(nav.getGlobalVisibleRect(rect));assertEquals(640,rect.bottom);assertTrue(rect.height()>=48);
            View gear=new InterfaceTest().control(nav,"설정");
            assertTrue(gear.getGlobalVisibleRect(rect));assertEquals(48,rect.width());assertTrue(rect.left>240);
            assertNull(new InterfaceTest().find(nav,"검사 체험"));
        }
    }
}

package dhg.client;

import java.util.Properties;

public final class HudLayoutTest {
    private static int n;
    private static void check(boolean value){
        if(!value)throw new AssertionError("layout check "+(n+1));
        n++;
    }
    private static void checkBox(HudLayout.Box box,int w,int h){
        check(box.left()>=4.99 && box.top()>=4.99 && box.right()<=w-4.99 && box.bottom()<=h-4.99);
    }
    public static void main(String[] args){
        var auto=HudLayout.DEFAULT;
        var f=auto.resolve(512,312,false,null);
        check(auto.linked() && f.strip().center()==256 && f.badges().top()==f.strip().top()+22);
        check(auto.resolve(512,312,true,new HudLayout.Area(0,0,117,75)).strip().left()>=125);
        var linked=auto.move(false,f,512,312,256,69);
        var moved=linked.resolve(512,312,true,null);
        check(moved.strip().top()==69 && moved.badges().top()==91);
        var split=linked.move(true,moved,512,312,220,166).resize(true,95);
        var detached=split.resolve(512,312,true,null);
        check(detached.strip().equals(moved.strip()));
        check(!split.linked() && split.playerSize()==95 && split.size()==100);
        check(split.move(false,detached,512,312,300,80).resolve(512,312,true,null).badges().equals(detached.badges()));
        var p=new Properties();
        split.write(p);check(HudLayout.read(p).equals(split));
        split.link(detached,512,312).write(p);check(HudLayout.read(p).equals(linked) && !p.containsKey("compass.players.size"));
        auto.write(p);check(HudLayout.read(p).equals(auto) && !p.containsKey("compass.position"));
        p.setProperty("compass.position","NaN,0");p.setProperty("compass.players.position","1,Infinity");
        p.setProperty("compass.size","bad");check(HudLayout.read(p).equals(auto));
        for(int w:new int[]{240,320,512,1024,1920})for(int h:new int[]{150,240,312,900}){
            for(int size:new int[]{1,60,95,125,160,999}){
                for(var original:new HudLayout[]{auto,linked,split}){
                    var layout=original.resize(false,size).resize(true,size);
                    var frame=layout.resolve(w,h,true,null);
                    checkBox(frame.strip(),w,h);checkBox(frame.badges(),w,h);
                    for(int edge:new int[]{-500,4000}){
                        var drag=layout.move(false,frame,w,h,edge,edge).resolve(w,h,false,null);
                        checkBox(drag.strip(),w,h);checkBox(drag.badges(),w,h);
                    }
                }
            }
        }
        System.out.println("HUD layout checks passed: "+n);
    }
}

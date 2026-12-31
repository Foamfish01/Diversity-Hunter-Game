package dhg;
import java.util.*;
import dhg.TrackingFrame.Point;
import static dhg.Match.Team.*;
/** Local microbenchmark for the feed and nearest-target calculation only. No network or world ticks. */
public final class TrackingBench {
 static volatile int sink;
 static final int N = 100;
 static List<Point> points(int i) {
  List<Point> roster = new ArrayList<>();
  for(int p=0;p<N;p++)roster.add(new Point(new UUID(1,p),"Player"+(100+p),p<90?HUNTER:RUNNER,
       p*1.26+i*.13,60+p%5,p%13*4-i*.21,true,false));
  return roster;
 }
 static double sq(Point p,Point q){
  double x=p.x()-q.x(),y=p.y()-q.y(),z=p.z()-q.z();return x*x+y*y+z*z;
 }
 static int run(boolean optimized,boolean moving,int count){
  int consumed=0;
  TrackingFrame last=null;
  for(int i=0;i<count;i++){
   List<Point> roster=points(moving?i:0);
   if(optimized)last=TrackingFrame.capture(last,roster,true,Rules.DEFAULT,73);
   for(var p:roster){
    String feed;
    UUID nearest=null;int nearby=0;
    if(optimized){
      var result=last.sight(p.id());
      feed=result.feed();
      if((i&1)==0){nearest=result.nearest();nearby=result.nearby();}
    }else{
      var b=new StringBuilder("1:73");
      for(var q:roster){
       if(q==p||!q.visible()||q.team()==WATCH)continue;
       String name=q.name();if(name.indexOf(':')>=0||name.indexOf(',')>=0)continue;
       var angle=Math.round(Math.toDegrees(Math.atan2(q.x()-p.x(),-(q.z()-p.z())))*10);
       b.append(',').append(name).append(':').append(angle).append(':').append(Math.round((float)Math.sqrt(sq(p,q))));
       if(q.team()!=p.team())b.append(",@").append(q.id()).append(':').append((int)Math.floor(q.x())).append(':').append((int)Math.floor(q.y())).append(':').append((int)Math.floor(q.z()));
      }
      feed=b.toString();
      if((i&1)==0){
       var targets=roster.stream().filter(q->q.visible()&&q.team()!=p.team()).sorted(Comparator.comparingDouble(q->sq(p,q))).toList();
       nearest=targets.getFirst().id();
       nearby=(int)targets.stream().filter(q->(float)Math.sqrt(sq(p,q))<=64).count();
      }
    }
    consumed+=feed.hashCode()+Objects.hashCode(nearest)+nearby;
   }
  }
  sink=consumed;return consumed;
 }
 public static void main(String[] args){
  for(boolean motion:new boolean[]{true,false}){
   for(int i=0;i<3;i++)if(run(false,motion,80)!=run(true,motion,80))throw new AssertionError();
   double[][] series=new double[2][7];
   for(int round=0;round<7;round++){
    for(int step=0;step<2;step++){
      int mode=(round+step)%2;
      long start=System.nanoTime();
      run(mode==1,motion,180);
      series[mode][round]=(System.nanoTime()-start)/180e6;
    }
   }
   for(double[] d:series)Arrays.sort(d);
   System.out.printf(Locale.ROOT,"Moving=%s median wall time %.4f -> %.4f ms/refresh, 100 players, 7x180%n",motion,series[0][3],series[1][3]);
  }
 }
}

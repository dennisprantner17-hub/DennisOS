package de.dennis.dennisos;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
public final class FloorPlanTest {
  private static int checked;
  private static void require(boolean value) {
    if (!value) throw new AssertionError("Check " + checked);
    checked++;
  }
  private interface Attempt { void run() throws Exception; }
  private static void rejects(Attempt action) {
    boolean rejected=false; try { action.run(); } catch(Exception e){rejected=true;}
    require(rejected);
  }
  private static byte[] doc(String version,String lights) {
    return ("{\"version\":"+version+",\"title\":\"Test\",\"image\":\"aW1hZ2U=\",\"lights\":"+lights+"}").getBytes(StandardCharsets.UTF_8);
  }
  public static void main(String[] args) throws Exception {
    String item="[{\"name\":\"Test light\",\"x\":0.5,\"y\":0.25}]";
    FloorPlanData valid=FloorPlanData.parse(doc("1",item));
    require(valid.lights.size()==1 && valid.lights.get(0).x==0.5 && valid.lights.get(0).y==0.25);
    rejects(()->FloorPlanData.parse(doc("2",item)));
    rejects(()->FloorPlanData.parse(doc("1","[]")));
    rejects(()->FloorPlanData.parse(doc("1",item.replace("0.5","1.1"))));
    rejects(()->FloorPlanData.parse(doc("1",item.replace("0.25","-0.1"))));
    rejects(()->FloorPlanData.parse(doc("1",item.replace("Test light",""))));
    require(FloorPlanData.read(new ByteArrayInputStream(new byte[8])).length==8);
    rejects(()->FloorPlanData.read(new ByteArrayInputStream(new byte[FloorPlanData.MAX_BYTES+1])));
    require(FloorPlanData.lanAddress("192.168.1.2:8765/abc").getHost().equals("192.168.1.2"));
    require(FloorPlanData.lanAddress("http://10.2.3.4:8765/abc").getHost().equals("10.2.3.4"));
    require(FloorPlanData.lanAddress("http://172.31.0.4:8765/abc").getHost().equals("172.31.0.4"));
    rejects(()->FloorPlanData.lanAddress("https://192.168.1.2:8765/abc"));
    rejects(()->FloorPlanData.lanAddress("127.0.0.1:8765/abc"));
    rejects(()->FloorPlanData.lanAddress("example.com:8765/abc"));
    rejects(()->FloorPlanData.lanAddress("192.168.1.2/abc"));
    rejects(()->FloorPlanData.lanAddress("172.32.0.5:8765/abc"));
    rejects(()->FloorPlanData.lanAddress("http://192.168.1.2:8765/"));
    rejects(()->FloorPlanData.lanAddress("http://test@192.168.1.2:8765/abc"));
    System.out.println("FloorPlanTest: "+checked+" checks passed.");
  }
}

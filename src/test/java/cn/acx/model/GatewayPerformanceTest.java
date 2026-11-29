package cn.acx.model;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class GatewayPerformanceTest {
 @Test void separatesGroupsAndKeepsOnlyRecentSamples(){
  var meter=new GatewayPerformance();
  assertEquals(4,meter.snapshot().groups().size());
  assertNull(meter.snapshot().groups().getFirst().p95Ms());
  for(int i=1;i<=130;i++)meter.record(true,false,true,i*1_000_000L);
  meter.record(true,false,false,999_000_000L);
  meter.record(false,true,true,42_000_000L);
  var rows=meter.snapshot().groups();
  assertEquals(128,rows.getFirst().count());
  assertEquals(127,rows.getFirst().succeeded());
  assertEquals(1,rows.getFirst().failed());
  assertEquals(67L,rows.getFirst().p50Ms());
  assertEquals(124L,rows.getFirst().p95Ms());
  assertEquals(0,rows.get(1).count());
  assertEquals(42L,rows.get(3).p95Ms());
 }
 @Test void failedOnlyAndInvalidDurationsDoNotInventLatency(){
  var meter=new GatewayPerformance();
  meter.record(true,true,false,7_000_000);
  meter.record(true,true,true,-1);
  var g=meter.snapshot().groups().get(1);
  assertEquals(1,g.count());assertEquals(1,g.failed());assertNull(g.p50Ms());assertNull(g.p95Ms());
 }
}

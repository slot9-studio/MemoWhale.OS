import com.ryuulee.memowhale.AnswerScorer;
public class DimsProbe {
  public static void main(String[] a) {
    String weak = "1. 先看设置里的耗电排行。\n2. 再清一下缓存。\n";   // 只有步骤，缺判据/止损/时间线
    String strong = "1. 打开设置看点应用耗电排行，记下前三名。\n2. 打开存储点清理，清缓存，做完看到剩余空间变大。\n"
      + "3. 拿一根超五类网线（约 15 元）直连路由器测一次下载速度。\n"
      + "成功判据：三晚记录表填满，晚高峰不低于白天 70%。\n"
      + "止损：第三晚仍无规律就停手报修。\n";
    System.out.println("弱答案: " + AnswerScorer.logLine("元宝", weak, "豆包", strong));
    System.out.println("强答案: " + AnswerScorer.logLine("元宝", strong, "豆包", weak));
  }
}
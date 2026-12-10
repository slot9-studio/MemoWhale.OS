import com.ryuulee.memowhale.ResponseGuard;
import java.nio.file.*;

public class RealPageGuardTest {
  public static void main(String[] a) throws Exception {
    String[] names = {"deepseek","kimi","doubao","glm"};
    int fired = 0;
    for (String n : names) {
      String s = Files.readString(Paths.get("D:/dsh-store/tmp/text-" + n + ".txt"), java.nio.charset.StandardCharsets.UTF_8);
      ResponseGuard.Kind k = ResponseGuard.page(s);
      System.out.println(n + " len=" + s.length() + " -> " + k);
      if (k != ResponseGuard.Kind.NONE) fired++;
    }
    System.out.println("=== real pages flagged: " + fired + " / " + names.length + " ===");
  }
}
import com.ryuulee.memowhale.ThresholdNote;
import java.nio.file.*;

public class ThresholdProbe {
    public static void main(String[] args) throws Exception {
        String in = new String(Files.readAllBytes(Paths.get(args[0])), "UTF-8");
        String out = ThresholdNote.annotate(in);
        Files.write(Paths.get(args[1]), out.getBytes("UTF-8"));
        System.out.println("in=" + in.length() + " out=" + out.length());
    }
}
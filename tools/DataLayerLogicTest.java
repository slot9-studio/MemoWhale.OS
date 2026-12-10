import com.ryuulee.memowhale.CardOps;
import com.ryuulee.memowhale.FolderStore;
import com.ryuulee.memowhale.MeetingStore;
import com.ryuulee.memowhale.MemoStore;
import com.ryuulee.memowhale.SearchOps;

import org.json.JSONObject;

/** 数据层纯逻辑离线单测（不碰 Context）：文件夹 JSON 互转 / 卡片显示名 / 搜索片段。 */
public class DataLayerLogicTest {

    static int pass = 0, fail = 0;
    static void must(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        // ---- ① 文件夹 JSON 往返 ----
        FolderStore.Folder d = new FolderStore.Folder();
        d.id = 12345L;
        d.name = "学习";
        d.color = "mint";
        d.order = 2;
        d.createdAt = 1000L;
        d.updatedAt = 2000L;
        JSONObject j = FolderStore.folderToJson(d);
        FolderStore.Folder back = FolderStore.folderFromJson(j);
        must("往返 id", back != null && back.id == 12345L);
        must("往返 name", back != null && "学习".equals(back.name));
        must("往返 color", back != null && "mint".equals(back.color));
        must("往返 order", back != null && back.order == 2);
        must("往返 时间", back != null && back.createdAt == 1000L && back.updatedAt == 2000L);

        // ---- ② 老数据缺字段 → 走默认 ----
        JSONObject bare = new JSONObject();
        bare.put("id", 7);
        FolderStore.Folder min = FolderStore.folderFromJson(bare);
        must("缺 name 给默认名", min != null && min.name != null && !min.name.isEmpty());
        must("缺 color 为空串", min != null && "".equals(min.color));
        must("缺 order 为 0", min != null && min.order == 0);
        must("id<=0 → null", FolderStore.folderFromJson(new JSONObject()) == null);
        must("null → null", FolderStore.folderFromJson(null) == null);
        must("color 空则不写进 JSON", !FolderStore.folderToJson(new FolderStore.Folder()).has("color"));

        // ---- ③ 卡片显示名 ----
        MemoStore.Memo m = new MemoStore.Memo();
        m.id = 1;
        MemoStore.Round r = new MemoStore.Round();
        r.rid = 1;
        r.text = "第一轮原文";
        m.rounds.add(r);
        must("无局外名 → 用第一轮", "第一轮原文".equals(CardOps.displayName(m)));
        m.customTitle = "我改的名字";
        must("有局外名 → 用局外名", "我改的名字".equals(CardOps.displayName(m)));
        m.customTitle = "   ";
        must("局外名全空格 → 回退原文", "第一轮原文".equals(CardOps.displayName(m)));
        must("空 memo → 空串", "".equals(CardOps.displayName((MemoStore.Memo) null)));

        MeetingStore.Meeting mt = new MeetingStore.Meeting();
        mt.title = "圆桌标题";
        must("圆桌无局外名 → title", "圆桌标题".equals(CardOps.displayName(mt)));
        mt.customTitle = "改名圆桌";
        must("圆桌有局外名", "改名圆桌".equals(CardOps.displayName(mt)));

        // ---- ④ 搜索片段 ----
        String body = "租房买洗衣机，预算 1500，波轮还是滚筒要看完排水方式再定。";
        String sn = SearchOps.snippetForTest(body, "滚筒");
        must("片段含关键词", sn != null && sn.contains("滚筒"));
        must("片段过长会截断", SearchOps.snippetForTest(new String(new char[400]).replace('\0', 'x'), "zzz").length() < 200);
        String empty = SearchOps.snippetForTest("", "x");
        must("空文本不炸", empty != null && empty.isEmpty());
        must("null 文本不炸", SearchOps.snippetForTest(null, "x") != null);

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}

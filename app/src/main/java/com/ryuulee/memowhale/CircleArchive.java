package com.ryuulee.memowhale;

/**
 * 把一场圆桌「归档」成一条备忘（2026-11-27 用户定义）。
 *
 * <p>规则：
 * <ul>
 *   <li>**原圆桌不删**（归档只是复制一份内容进备忘；删不删由用户自己再选）</li>
 *   <li>标题继承：第一轮的正文就是圆桌标题</li>
 *   <li>第一轮信息 = 问题 + 追问 + 追问的答案（追问的问答已经在 `meeting.supplement` 里，
 *       格式是「【第 N 次补充】问：… 答：…」，这里原样带上）</li>
 *   <li>下面自动挂一轮回答 = 圆桌的结论（`meeting.result`）；**没跑完的会也能归档**，那就没有回答</li>
 *   <li>带上 `origin="circle"` + `circleId` + `seats`，好让卡片认出「这是圆桌来的」并画参会小人</li>
 * </ul>
 */
public final class CircleArchive {

    private CircleArchive() { }

    /** 造一条待写入的备忘（不落盘，调用方负责 append + save）。 */
    public static MemoStore.Memo build(MeetingStore.Meeting m) {
        MemoStore.Memo memo = new MemoStore.Memo();
        long now = System.currentTimeMillis();
        memo.id = now;
        memo.created = m.created > 0 ? m.created : now;
        memo.origin = "circle";
        memo.circleId = m.id;
        memo.seats = joinSeats(m.seats);

        String title = m.title == null || m.title.trim().isEmpty() ? "圆桌" : m.title.trim();
        StringBuilder text = new StringBuilder(title);
        if (m.supplement != null && !m.supplement.trim().isEmpty()) {
            text.append("\n\n").append(m.supplement.trim());
        }

        MemoStore.Round r = new MemoStore.Round();
        r.rid = 1;
        r.text = text.toString();
        r.created = memo.created;
        memo.rounds.add(r);

        String out = m.result == null ? "" : m.result.trim();
        if (!out.isEmpty()) {
            MemoStore.Answer a = new MemoStore.Answer();
            a.rid = 1;
            a.text = out;
            a.created = now;
            a.ai = "圆桌";
            a.summary = true;
            memo.answers.add(a);
        }
        memo.nextRid = 2;
        return memo;
    }

    private static String joinSeats(String[] seats) {
        if (seats == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : seats) {
            if (s == null || s.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        return sb.toString();
    }

    /** 这场圆桌是不是已经归档过了（按 circleId 查）。 */
    public static boolean alreadyArchived(java.util.List<MemoStore.Memo> memos, long circleId) {
        for (MemoStore.Memo m : memos) {
            if ("circle".equals(m.origin) && m.circleId == circleId) return true;
        }
        return false;
    }
}

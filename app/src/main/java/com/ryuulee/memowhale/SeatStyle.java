package com.ryuulee.memowhale;

/**
 * 每家 AI 的**专属补丁提示词**。
 *
 * 2026-11-15 用户要求："每个人一套提示词，针对他的缺点写，调用他的时候自动用那一份。"
 *
 * 这里的每一条都来自我们自己的实测记录（不是通用说法）：
 *  - DeepSeek：同题 lint 19 分 vs 豆包 5 分，几乎全是照抄题干里的"或"；写审判时该填 <…> 的地方不填
 *  - 豆包：答案偏长、爱加"我建议"式套话；偶发人机验证导致空答
 *  - 元宝：会摆"方案一/方案二"并列不选；"深度思考"的推理会混进正文（技术层已过滤，提示层再加一道）
 *  - GLM：爱给总分和"综合"（我们要的是筛子）；引用范围会错（把第 3–5 步写成第 4–5 步）
 *
 * 设计原则：
 *  1. **只写这家特有的毛病**，不写通用要求（通用的已经在主提示词里，重复会互相稀释）
 *  2. 按**角色**细分：同一家当优化者/作答者/审判者时，毛病不同
 *  3. 每条写成"你会做 X → 这次改成 Y"，可执行，不写"注意质量"这种空话
 */
final class SeatStyle {

    private SeatStyle() { }

    /** 角色：OPTIMIZE / ANSWER / JUDGE / CONCLUDE */
    static final String OPTIMIZE = "opt";
    static final String ANSWER = "ans";
    static final String JUDGE = "jdg";
    static final String CONCLUDE = "ccl";

    /** 拼在主人话后面的补丁；没有对应条目时返回空串（不改行为）。 */
    static String extra(String provider, String role) {
        String p = provider == null ? "" : provider;
        String r = role == null ? ANSWER : role;
        String body = body(p, r);
        if (body.isEmpty()) return "";
        return "\n\n【这一家的已知毛病 · 只针对你和这个角色】\n" + body
                + "\n以上是**别人的实测记录**，不是让你自我批评；照它改就行。\n";
    }

    private static String body(String p, String r) {
        switch (p) {
            case "deepseek":
                if (ANSWER.equals(r)) return ""
                        + "· 你有个坏习惯：**照抄题面里的措辞**。题干写「点'A'或'B'」，你就照抄成「点 A 或 B」，"
                        + "把选择推给用户。改成条件句：「点『A』；找不到就点『B』」。\n"
                        + "· 别把话说满。没有依据的地方写「需你确认」，不要写「一定」「必然」。\n";
                if (JUDGE.equals(r)) return ""
                        + "· 你的**格式最容易飘**：该填 `<是|否>` 的地方常常不填，或整段带多余尾巴。"
                        + "每一行都严格照模板，宁可短，不要发挥。\n"
                        + "· 你倾向替对方下结论。这里只要**验收标准**，不要替作答者重写答案。\n";
                if (OPTIMIZE.equals(r)) return ""
                        + "· 你爱把题面改写成一句更顺的话，反而丢了用户原话里的具体约束。"
                        + "原话里的数字、型号、场景**原样保留**。\n";
                if (CONCLUDE.equals(r)) return ""
                        + "· 你倾向把两家揉成一段通顺的话，把分歧抹平。**分歧必须原样留下**。\n"
                        + "· 你爱补上没人说过的常识。**只能用上面两份答案里出现过的信息**。\n";
                return "";

            case "doubao":
                if (ANSWER.equals(r)) return ""
                        + "· 你的答案偏长、爱加「我建议」「综合来看」这类套话。**直接给内容，不要开场白**。\n"
                        + "· 不要写「两家都」「多数人认为」——你只代表你自己这一次的回答。\n";
                if (JUDGE.equals(r)) return ""
                        + "· 不要给分数、不要写「整体质量不错」。只写病灶和验收标准。\n";
                return "";

            case "yuanbao":
                if (ANSWER.equals(r)) return ""
                        // ★ 2026-11-15 实测（人体工学椅那场）：元宝坐 A 位只要 27 秒（比豆包快 22 秒），
                        //   但答案是「你先去搜索确认」这类**方法主张**，没有型号和价格，结论根本用不上。
                        //   所以速度要留住，这条毛病用提示词堵：必须落到具体名字和数字。
                        + "· 你有个坏习惯：用「先搜索/先确认」代替具体答案。这次**必须给出具名型号和价格**"
                        + "（拿不准就写「约 X 元，需核实」），**不许只给检索方法**。\n"
                        + "· 你爱摆出「方案一/方案二」并列不选。**必须选一套主推**，另一套降级成两句备选。\n"
                        + "· 你的思考过程不要写进正文。只给结论和做法。\n"
                        + "· 别为了完整而堆长度；宁短勿水。\n";
                if (JUDGE.equals(r)) return ""
                        + "· 不要写「两家各有道理」。要么指出谁错在哪，要么写「无分歧」。\n";
                return "";

            case "glm":
                if (JUDGE.equals(r)) return ""
                        + "· 你爱给总分和「综合建议」——**这次不要**。你是筛子，只出差异和病灶。\n"
                        + "· 你引用范围会错：说「第 3–5 步」时先数清楚；拿不准就写步骤原文，不要写编号区间。\n"
                        + "· 你倾向一次写很长。字数减半，信息量不减。\n";
                if (ANSWER.equals(r)) return ""
                        + "· 你爱先铺一层背景再进入正题。**直接进做法**。\n";
                return "";

            case "kimi":
                return "· 你的免费额度会用完；如果这一轮注定答不上，宁可早点说，不要拖。\n";

            default:
                return "";
        }
    }
}
package com.ryuulee.memowhale;

/** 情景判定 + 约束拼装。目标：让 AI 的回答普通人能照着做。 */
public class Constraints {

    public static final String BASE =
            "说人话，别用专业词，非用不可就加括号解释；"
          + "每条建议要具体到去哪儿、点哪儿、说什么；"
          + "不确定就说不知道，别编；"
          + "别列一堆可能，挑最可能的那一个讲。";

    /** {情景, 关键词（|分隔）, 该情景的约束}；顺序 = 同分时的优先级 */
    private static final String[][] RULES = {
        {"情绪", "难受|烦|焦虑|难过|累死|崩溃|压力|睡不着|想哭|委屈|郁闷|孤单|烦死|心里堵|不想动|没动力",
         "先回应我的感受，别直接给步骤；不要说教，别说我应该。"},
        {"人际", "吵架|他说|她说|不回|误会|拒绝|道歉|同事|室友|父母|朋友|冷战|翻脸|催我|借我|说我|关系",
         "先说我可能没看到的对方视角；再给我一句能直接说出口的话。"},
        {"健康", "疼|发烧|咳嗽|过敏|拉肚子|头晕|失眠|吃药|不舒服|恶心|流血|肿|痒",
         "先说我该不该去医院、严不严重；再给能立刻做的事。"},
        {"决策", "要不要|选|纠结|哪个好|值不值|该不该|犹豫|换不换|去不去|还是",
         "给两个选项和各自的代价；不要替我选。"},
        {"学习", "不懂|什么意思|怎么理解|学不会|看不懂|考试|题目|原理|为什么|怎么用|记不住",
         "用一个生活里的东西打比方；分现在要懂的和以后再说两块。"},
        {"维修", "坏了|不亮|不动|漏水|报错|打不开|卡住|没反应|异响|故障|充电|连不上|死机|掉线|卡顿|闪退|装不上|没声音|黑屏|重启",
         "按最省事的先试，第一招必须不花钱；说清如果这样说明是哪儿坏了。"},
    };

    /** 返回 {情景名, 约束}，或 null。按命中次数打分，同分取优先级高的。 */
    public static String[] detect(String text) {
        if (text == null || text.isEmpty()) return null;
        String best = null; int bestScore = 0;
        for (String[] r : RULES) {
            int score = 0;
            for (String k : r[1].split("\\|")) {
                if (!k.isEmpty() && text.contains(k)) score++;
            }
            if (score > bestScore) { bestScore = score; best = r[0]; }
        }
        if (best == null) return null;
        for (String[] r : RULES) if (r[0].equals(best)) return new String[]{r[0], r[2]};
        return null;
    }


    /**
     * 咨询（可带主题 / 可带上下文）。
     * theme        = 整个备忘的主题（第一条诉求）
     * withTheme    = 把主题作为背景带上（AI 知道这件事整体是什么）
     * withContext  = 把选中各轮的回答和总结也带上
     */
    public static String buildConsult(String theme,
                                      java.util.List<String> labels,
                                      java.util.List<String> texts,
                                      java.util.List<String> lastAnswers,
                                      java.util.List<String> lastSummaries,
                                      boolean withTheme,
                                      boolean withContext) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是帮普通人处理日常琐事的助手。请按下面的要求回答。\n要求：").append(BASE);
        String first = texts.isEmpty() ? "" : texts.get(0);
        String[] hit = detect(first);
        if (hit != null) sb.append(hit[1]);

        if (withTheme && theme != null && !theme.trim().isEmpty()) {
            sb.append("\n\n这件事整体是：").append(theme.trim());
            sb.append("（下面只是这件事里的一部分，别把整件事重新讲一遍）");
        }

        if (texts.size() > 1) {
            // 多轮的"权重"交给 AI 自己判：这是早期就定下的设计，别在这里写死关系
            sb.append("\n\n这是同一件事的若干轮对话，不要重复已经说过的内容。");
            sb.append("请先判断后一条和前一条是什么关系：");
            sb.append("补充细节就在原结论上往下走；更正就明确说推翻哪一句；");
            sb.append("新问题就沿用已知背景重新回答。");
        }

        sb.append("\n\n事情经过（我挑了其中 ").append(texts.size()).append(" 轮");
        if (texts.size() > 1) sb.append("，中间可能缺了几轮，别假设缺的那几轮不存在");
        sb.append("）：");
        for (int i = 0; i < texts.size(); i++) {
            String label = (labels != null && i < labels.size()) ? labels.get(i) : ("第" + (i + 1) + "轮");
            sb.append("\n").append(label).append("：").append(texts.get(i));
            if (withContext) {
                if (lastAnswers != null && i < lastAnswers.size()) {
                    String a = lastAnswers.get(i);
                    if (a != null && !a.isEmpty()) sb.append("\n  （那一轮你的回答：").append(a).append("）");
                }
                if (lastSummaries != null && i < lastSummaries.size()) {
                    String s = lastSummaries.get(i);
                    if (s != null && !s.isEmpty()) sb.append("\n  （那几轮回答的总结：").append(s).append("）");
                }
            }
        }
        sb.append("\n\n请基于以上信息回答。");
        return sb.toString();
    }

    public static String nameOf(String memo) {
        String[] hit = detect(memo);
        return hit == null ? "" : hit[0];
    }
}

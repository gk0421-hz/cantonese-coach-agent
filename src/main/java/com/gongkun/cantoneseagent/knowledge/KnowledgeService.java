package com.gongkun.cantoneseagent.knowledge;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class KnowledgeService {

    private final List<KnowledgeNote> notes = List.of(
            new KnowledgeNote(
                    "KB-001",
                    "粤语第一声 高平调 55",
                    "六声基础",
                    "第一声用55表示，特点是高而平。发音时起点要高，并保持音高稳定，不要中途上升或下降。"),
            new KnowledgeNote(
                    "KB-002",
                    "粤语第二声 高升调 35",
                    "六声基础",
                    "第二声用35表示，从中高位置向高位置上升。可以先发一个较高的平音，再短促上扬。"),
            new KnowledgeNote(
                    "KB-003",
                    "粤语第三声 中平调 33",
                    "六声基础",
                    "第三声用33表示，位于中音区并且保持平直。常见问题是起点偏低或尾部下滑，听起来会接近第四声。"),
            new KnowledgeNote(
                    "KB-004",
                    "粤语第四声 低降调 21",
                    "六声基础",
                    "第四声用21表示，从较低位置继续下降。起点不能太高，下降动作要短而清楚。"),
            new KnowledgeNote(
                    "KB-005",
                    "粤语第五声 低升调 13",
                    "六声基础",
                    "第五声用13表示，从低位置向中低位置上升。它的上升幅度小于第二声，不要读成明显的高升调。"),
            new KnowledgeNote(
                    "KB-006",
                    "粤语第六声 低平调 22",
                    "六声基础",
                    "第六声用22表示，位于低音区并保持平直。不要把低平调拖成下降调，否则会与第四声接近。"),
            new KnowledgeNote(
                    "KB-007",
                    "入声字与短促收音",
                    "韵尾规则",
                    "粤语入声以-p、-t、-k结尾，发音短促，不能额外拖出一个元音。练习时应先确认韵尾，再保持元音短而完整。"),
            new KnowledgeNote(
                    "KB-008",
                    "鼻音韵尾 -m 与 -n",
                    "韵母规则",
                    "-m需要双唇闭合，-n则由舌尖抵住上齿龈。两者不能用普通话的前后鼻音直接替代，应观察发音结束时的口型。"),
            new KnowledgeNote(
                    "KB-009",
                    "鼻音韵尾 -ng",
                    "韵母规则",
                    "-ng发音时舌根抬起并阻塞气流。练习时可以延长韵尾，感受舌根位置，再恢复正常语速。"),
            new KnowledgeNote(
                    "KB-010",
                    "用最小对立词练声调",
                    "训练方法",
                    "选择韵母和声母相同、只有声调不同的一组字词进行听辨与跟读。先确认听到的调型和音区，再录音对比，能有效减少近似调混淆。"),
            new KnowledgeNote(
                    "KB-011",
                    "影子跟读与录音复盘",
                    "训练方法",
                    "先听完整示范，再延迟半秒到一秒同步跟读。录音后只检查一个目标，例如第三声是否保持中平，避免一次纠正过多问题。"),
            new KnowledgeNote(
                    "KB-012",
                    "用音高曲线理解粤语声调",
                    "评测说明",
                    "基频曲线可以反映声调的大致走势，但会受到声线、语速和情绪影响。评测时应结合相对音区、起止音高和标准模板，不应只看单个基频点。"),
            new KnowledgeNote(
                    "KB-013",
                    "低降调21与低平调22的区别",
                    "易错对比",
                    "第四声21需要明确下降，第六声22则保持低而平。若第六声尾部明显下滑，会被判断为低降；若第四声没有下降，则可能与低平混淆。"),
            new KnowledgeNote(
                    "KB-014",
                    "低升调13与高升调35的区别",
                    "易错对比",
                    "第五声13从低音区升到中低音区，第二声35从中高音区升到高音区，前者不仅起点低，整体音区也更低。"));

    public List<KnowledgeNote> all() {
        return notes;
    }

    public List<SearchResult> search(String query, int limit) {
        String normalized = query == null ? "" : query.trim().toLowerCase();
        if (normalized.isEmpty()) {
            return List.of();
        }
        int max = Math.max(1, Math.min(limit, 8));
        List<Scored> scored = new ArrayList<>();
        Set<String> bigrams = cjkBigrams(normalized);
        for (KnowledgeNote note : notes) {
            String title = note.title().toLowerCase();
            String content = note.content().toLowerCase();
            double score = 0;
            if (title.contains(normalized) || content.contains(normalized)) {
                score += title.contains(normalized) ? 10 : 4;
            }
            for (String bigram : bigrams) {
                if (title.contains(bigram)) {
                    score += 4;
                }
                if (content.contains(bigram)) {
                    score += 1.5;
                }
            }
            for (char c : normalized.toCharArray()) {
                if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                    if (title.indexOf(c) >= 0) {
                        score += 0.7;
                    }
                    if (content.indexOf(c) >= 0) {
                        score += 0.15;
                    }
                }
            }
            if (score > 0) {
                scored.add(new Scored(note, score));
            }
        }
        return scored.stream()
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .limit(max)
                .map(item -> new SearchResult(
                        item.note().id(),
                        item.note().title(),
                        item.note().category(),
                        excerpt(item.note().content(), normalized),
                        Math.round(item.score() * 100.0) / 100.0))
                .toList();
    }

    private static Set<String> cjkBigrams(String text) {
        Set<String> result = new LinkedHashSet<>();
        List<Character> run = new ArrayList<>();
        for (char c : text.toCharArray()) {
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                run.add(c);
            } else {
                addBigrams(run, result);
            }
        }
        addBigrams(run, result);
        return result;
    }

    private static void addBigrams(List<Character> run, Set<String> target) {
        for (int i = 0; i + 1 < run.size(); i++) {
            target.add("" + run.get(i) + run.get(i + 1));
        }
        run.clear();
    }

    private static String excerpt(String content, String query) {
        if (content.length() <= 92) {
            return content;
        }
        int index = content.indexOf(query);
        int start = Math.max(0, index < 0 ? 0 : index - 20);
        int end = Math.min(content.length(), start + 92);
        return content.substring(start, end) + (end < content.length() ? "..." : "");
    }

    private record Scored(KnowledgeNote note, double score) {
    }

    public record SearchResult(
            String id,
            String title,
            String category,
            String excerpt,
            double score) {
    }
}

package com.simlect.document;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import com.knuddels.jtokkit.api.IntArrayList;
import com.simlect.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 结构优先 + token 窗口重叠分片。
 * <p>
 * 规则：先按 section 输出；单 section 超过 maxTokens 时按段落/句子聚合再做 token 窗口，
 * 窗口间保留 overlapTokens 重叠；过小分片尽量与同 section 相邻分片合并。
 */
@Component
public class StructureChunker {

    private final Encoding encoding = Encodings.newDefaultEncodingRegistry()
            .getEncoding(EncodingType.CL100K_BASE);

    private final int maxTokens;

    private final int overlapTokens;

    private final int minTokens;

    private final int maxChunksPerDoc;

    public StructureChunker(@Value("${rag.document.chunk-max-tokens:600}") int maxTokens,
                            @Value("${rag.document.chunk-overlap-tokens:80}") int overlapTokens,
                            @Value("${rag.document.chunk-min-tokens:80}") int minTokens,
                            @Value("${rag.document.chunk-max-per-doc:2000}") int maxChunksPerDoc) {
        this.maxTokens = maxTokens;
        this.overlapTokens = overlapTokens;
        this.minTokens = minTokens;
        this.maxChunksPerDoc = maxChunksPerDoc;
    }

    public List<ChunkDraft> chunk(List<DocumentSection> sections) {
        List<ChunkDraft> result = new ArrayList<>();
        if (sections == null) {
            return result;
        }
        for (DocumentSection section : sections) {
            if (section == null || section.text() == null || section.text().isBlank()) {
                continue;
            }
            String prefix = section.headingPath() == null ? "" : section.headingPath().trim();
            String body = section.text().trim();
            List<ChunkDraft> drafts = mergeSmall(chunkSection(prefix, body, section), prefix);
            result.addAll(drafts);
            if (result.size() > maxChunksPerDoc) {
                throw new BusinessException("文档分片数量超过上限 " + maxChunksPerDoc);
            }
        }
        return result;
    }

    private List<ChunkDraft> chunkSection(String prefix, String body, DocumentSection section) {
        List<ChunkDraft> drafts = new ArrayList<>();
        // 标题前缀也属于分片内容，必须从 maxTokens 预算中扣除，避免最终分片超过上限
        int prefixTokens = prefix.isEmpty() ? 0 : encoding.countTokens(prefix + "\n\n");
        int budget = Math.max(1, maxTokens - prefixTokens);
        if (encoding.countTokens(body) <= budget) {
            drafts.add(buildDraft(prefix, body, section));
            return drafts;
        }
        List<Unit> units = splitUnits(body, budget);
        int total = units.size();
        int start = 0;
        while (start < total) {
            int index = start;
            int tokens = 0;
            StringBuilder buffer = new StringBuilder();
            while (index < total) {
                Unit unit = units.get(index);
                if (tokens > 0 && tokens + unit.tokens() > budget) {
                    break;
                }
                if (tokens == 0 && unit.tokens() > budget) {
                    break;
                }
                if (buffer.length() > 0) {
                    buffer.append('\n');
                }
                buffer.append(unit.text());
                tokens += unit.tokens();
                index++;
            }
            if (index == start) {
                // 单个段落/句子超过窗口：按 token 硬切
                drafts.addAll(hardSplit(prefix, units.get(start).text(), section, budget));
                start++;
                continue;
            }
            drafts.add(buildDraft(prefix, buffer.toString(), section));
            if (index >= total) {
                break;
            }
            int next = index;
            int overlap = 0;
            while (next - 1 >= start) {
                Unit previous = units.get(next - 1);
                if (previous.tokens() > maxTokens / 2) {
                    break;
                }
                if (overlap > 0 && overlap + previous.tokens() > overlapTokens) {
                    break;
                }
                overlap += previous.tokens();
                next--;
                if (overlap >= overlapTokens) {
                    break;
                }
            }
            if (next <= start) {
                next = start + 1;
            }
            start = next;
        }
        return drafts;
    }

    private List<ChunkDraft> hardSplit(String prefix, String text, DocumentSection section, int budget) {
        List<ChunkDraft> drafts = new ArrayList<>();
        IntArrayList tokens = encoding.encode(text);
        int total = tokens.size();
        int overlap = Math.min(overlapTokens, Math.max(0, budget - 1));
        int start = 0;
        while (start < total) {
            int end = Math.min(start + budget, total);
            IntArrayList slice = new IntArrayList(end - start);
            for (int i = start; i < end; i++) {
                slice.add(tokens.get(i));
            }
            drafts.add(buildDraft(prefix, encoding.decode(slice), section));
            if (end >= total) {
                break;
            }
            start = Math.max(end - overlap, start + 1);
        }
        return drafts;
    }

    private List<Unit> splitUnits(String body, int budget) {
        List<Unit> units = new ArrayList<>();
        for (String line : body.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (encoding.countTokens(trimmed) <= budget) {
                units.add(new Unit(trimmed, encoding.countTokens(trimmed)));
                continue;
            }
            for (String sentence : trimmed.split("(?<=[。！？!?；;])")) {
                String trimmedSentence = sentence.trim();
                if (!trimmedSentence.isEmpty()) {
                    units.add(new Unit(trimmedSentence, encoding.countTokens(trimmedSentence)));
                }
            }
        }
        if (units.isEmpty()) {
            units.add(new Unit(body, encoding.countTokens(body)));
        }
        return units;
    }

    private List<ChunkDraft> mergeSmall(List<ChunkDraft> drafts, String prefix) {
        List<ChunkDraft> merged = new ArrayList<>();
        for (ChunkDraft draft : drafts) {
            if (!merged.isEmpty()) {
                ChunkDraft previous = merged.get(merged.size() - 1);
                if (previous.tokenCount() < minTokens || draft.tokenCount() < minTokens) {
                    if (previous.tokenCount() + draft.tokenCount() <= maxTokens) {
                        merged.set(merged.size() - 1, combine(previous, draft, prefix));
                        continue;
                    }
                }
            }
            merged.add(draft);
        }
        return merged;
    }

    private ChunkDraft combine(ChunkDraft previous, ChunkDraft draft, String prefix) {
        String content = previous.content() + "\n\n" + bodyOf(draft, prefix);
        return new ChunkDraft(previous.headingPath(), content, encoding.countTokens(content),
                minPage(previous.pageFrom(), draft.pageFrom()), maxPage(previous.pageTo(), draft.pageTo()));
    }

    private String bodyOf(ChunkDraft draft, String prefix) {
        if (prefix.isEmpty()) {
            return draft.content();
        }
        if (draft.content().startsWith(prefix)) {
            return draft.content().substring(prefix.length()).replaceFirst("^\\n\\n", "");
        }
        return draft.content();
    }

    private ChunkDraft buildDraft(String prefix, String body, DocumentSection section) {
        String content = prefix.isEmpty() ? body : prefix + "\n\n" + body;
        return new ChunkDraft(section.headingPath() == null ? "" : section.headingPath().trim(),
                content, encoding.countTokens(content), section.pageFrom(), section.pageTo());
    }

    private Integer minPage(Integer left, Integer right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return Math.min(left, right);
    }

    private Integer maxPage(Integer left, Integer right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return Math.max(left, right);
    }

    private record Unit(String text, int tokens) {
    }
}

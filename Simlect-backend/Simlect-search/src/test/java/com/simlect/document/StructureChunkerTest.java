package com.simlect.document;

import com.simlect.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureChunkerTest {

    @Test
    void shortSectionProducesSingleChunkWithHeadingPrefix() {
        StructureChunker chunker = new StructureChunker(600, 80, 80, 2000);
        List<DocumentSection> sections = List.of(new DocumentSection("指南 > 安装", "运行 npm install。", null, null));

        List<ChunkDraft> chunks = chunker.chunk(sections);

        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).content().startsWith("指南 > 安装\n\n"));
        assertTrue(chunks.get(0).tokenCount() > 0);
        assertEquals("指南 > 安装", chunks.get(0).headingPath());
    }

    @Test
    void longSectionSplitsWithOverlap() {
        StructureChunker chunker = new StructureChunker(120, 20, 10, 2000);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            text.append("第").append(i).append("句包含一些用于测试分片窗口的中文文本内容。\n");
        }
        List<DocumentSection> sections = List.of(new DocumentSection("长文", text.toString(), 1, 3));

        List<ChunkDraft> chunks = chunker.chunk(sections);

        assertTrue(chunks.size() > 1);
        for (ChunkDraft chunk : chunks) {
            assertTrue(chunk.content().startsWith("长文\n\n"));
            assertEquals(1, chunk.pageFrom());
            assertEquals(3, chunk.pageTo());
        }
        String[] firstLines = chunks.get(0).content().split("\n");
        String lastLine = firstLines[firstLines.length - 1];
        assertTrue(chunks.get(1).content().contains(lastLine), "相邻分片应存在重叠");
    }

    @Test
    void headingPrefixCountsTowardMaxTokens() {
        StructureChunker chunker = new StructureChunker(60, 10, 10, 2000);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 120; i++) {
            text.append("用于验证标题前缀计入分片上限的测试文本。");
        }

        List<ChunkDraft> chunks = chunker.chunk(
                List.of(new DocumentSection("很长的标题 > 很长的子标题", text.toString(), null, null)));

        assertTrue(chunks.size() > 1);
        chunks.forEach(chunk -> assertTrue(chunk.tokenCount() <= 60));
    }

    @Test
    void oversizedSingleUnitIsHardSplit() {
        StructureChunker chunker = new StructureChunker(20, 5, 5, 2000);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            text.append("词");
        }
        List<ChunkDraft> chunks = chunker.chunk(List.of(new DocumentSection("", text.toString(), null, null)));

        assertTrue(chunks.size() > 1);
        chunks.forEach(chunk -> assertTrue(chunk.tokenCount() <= 40));
    }

    @Test
    void maxChunksPerDocExceededThrows() {
        StructureChunker chunker = new StructureChunker(20, 5, 5, 1);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            text.append("字");
        }

        assertThrows(BusinessException.class,
                () -> chunker.chunk(List.of(new DocumentSection("", text.toString(), null, null))));
    }

    @Test
    void blankSectionsIgnored() {
        StructureChunker chunker = new StructureChunker(600, 80, 80, 2000);

        assertTrue(chunker.chunk(List.of(new DocumentSection("A", "  ", null, null))).isEmpty());
        assertNotEquals(0, chunker.chunk(List.of(new DocumentSection("A", "内容", null, null))).size());
    }
}

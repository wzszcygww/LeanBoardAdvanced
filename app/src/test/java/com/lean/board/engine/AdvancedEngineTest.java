package com.lean.board.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Advanced：强度百分比、围棋胜率校准与引擎输出监听的基础测试。 */
public class AdvancedEngineTest {

    @Test
    public void goPercentCaps() {
        assertEquals(100, Levels.goMaxPercent(0));
        assertEquals(50, Levels.goMaxPercent(1));
        assertEquals(10, Levels.goMaxPercent(2));
        assertEquals(100, Levels.goMaxPercentRows(9));
        assertEquals(50, Levels.goMaxPercentRows(13));
        assertEquals(10, Levels.goMaxPercentRows(19));
        assertEquals(1, Levels.clampPercent(-5));
        assertEquals(100, Levels.clampPercent(999));
    }

    @Test
    public void goWinrateCalibration() {
        // 空盘基线校准为五五开
        assertEquals(0.5f, EngineHub.calibrateGoBlack(9, false, 0.0753), 0.005f);
        assertEquals(0.5f, EngineHub.calibrateGoBlack(9, true, 0.2867), 0.005f);
        assertEquals(0.5f, EngineHub.calibrateGoBlack(13, false, 0.2338), 0.005f);
        assertEquals(0.5f, EngineHub.calibrateGoBlack(19, false, 0.3675), 0.005f);
        // 相对空盘占优/劣势的单调性
        float up = EngineHub.calibrateGoBlack(9, false, 0.50);
        float down = EngineHub.calibrateGoBlack(9, false, 0.01);
        assertTrue("黑方占优应高于 50%", up > 0.5f);
        assertTrue("黑方劣势应低于 50%", down < 0.5f);
        assertTrue(up > down);
    }

    @Test
    public void stockfishAssetDirIsNotEmpty() {
        // EngineAssets.ensure() 会把空/缺失的 assets/engines/stockfish 当成文件去 open 而失败，
        // 导致 Stockfish 静默回退到内置 AI；这里锁定该目录必须至少有一个占位文件。
        java.io.File dir = new java.io.File("src/main/assets/engines/stockfish");
        assertTrue("缺少 assets/engines/stockfish 目录", dir.isDirectory());
        String[] files = dir.list();
        assertTrue("assets/engines/stockfish 不能为空目录", files != null && files.length > 0);
    }

    @Test
    public void chessStrengthHelpersAreMonotonic() {
        assertEquals(8, EngineHub.multiPvForStrength(1));
        assertEquals(8, EngineHub.multiPvForStrength(15));
        assertEquals(6, EngineHub.multiPvForStrength(16));
        assertEquals(4, EngineHub.multiPvForStrength(36));
        assertEquals(3, EngineHub.multiPvForStrength(56));
        assertEquals(2, EngineHub.multiPvForStrength(76));
        assertEquals(1, EngineHub.multiPvForStrength(91));
        assertEquals(1, EngineHub.multiPvForStrength(100));
        assertTrue(EngineHub.moveTimeForStrength(1) < EngineHub.moveTimeForStrength(50));
        assertTrue(EngineHub.moveTimeForStrength(50) < EngineHub.moveTimeForStrength(100));
        assertEquals(1600L, EngineHub.moveTimeForStrength(100));
        assertEquals(10, Levels.chessLegacyPercent(0));
        assertEquals(30, Levels.chessLegacyPercent(1));
        assertEquals(55, Levels.chessLegacyPercent(2));
        assertEquals(100, Levels.chessLegacyPercent(3));
        assertEquals(65, Levels.chessLegacyPercent(65));
    }

    @Test
    public void engineProcCollectsLinesUntilMatch() throws Exception {
        EngineProc p = new EngineProc(new String[]{
                "/bin/sh", "-c",
                "while IFS= read -r l; do echo 'INFO WINRATE 0.75'; echo 'INFO EVAL 12'; echo '7,7'; done"
        }, null);
        try {
            p.send("BOARD");
            final float[] wr = {-1f};
            final int[] infos = {0};
            String line = p.waitMatch(
                    s -> s.matches("^-?\\d+,-?\\d+$"),
                    5000,
                    s -> {
                        infos[0]++;
                        if (s.startsWith("INFO WINRATE ")) {
                            wr[0] = Float.parseFloat(s.substring("INFO WINRATE ".length()).trim());
                        }
                    });
            assertEquals("7,7", line);
            assertEquals(0.75f, wr[0], 0.001f);
            assertEquals(2, infos[0]);
            p.drain();
            p.send("NEXT");
            assertEquals("7,7", p.waitPrefix("7,7", 5000));
        } finally {
            p.kill();
        }
    }
}
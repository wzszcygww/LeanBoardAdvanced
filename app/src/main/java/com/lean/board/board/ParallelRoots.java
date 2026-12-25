package com.lean.board.board;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 方形棋 AI 的根节点并行搜索池：每个候选着法在独立的棋盘副本上搜索，
 * 线程数按设备 CPU 核数自动取 1..8，不阻塞主线程。
 */
final class ParallelRoots {

    static final int MAX_WORKERS = 8;

    /** 测试或性能调试可关闭并行；默认开启。 */
    static volatile boolean enabled = true;

    private ParallelRoots() {
    }

    static int workerCount() {
        int n = Runtime.getRuntime().availableProcessors();
        return Math.max(1, Math.min(MAX_WORKERS, n));
    }

    static boolean canParallel(int rootCount) {
        return enabled && workerCount() > 1 && rootCount > 1;
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(workerCount(), r -> {
        Thread t = new Thread(r, "square-ai-worker");
        t.setDaemon(true);
        return t;
    });

    static List<Future<int[]>> submitAll(List<Callable<int[]>> tasks) {
        try {
            return POOL.invokeAll(tasks);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new java.util.ArrayList<>();
        }
    }

    /** 便捷创建任务：worker 返回 {score, aborted(0/1), nodes}。 */
    static Callable<int[]> task(final Runnable setup, final Callable<int[]> run) {
        return () -> {
            if (setup != null) setup.run();
            return run.call();
        };
    }

    static AtomicInteger sharedAlpha() {
        return new AtomicInteger();
    }
}

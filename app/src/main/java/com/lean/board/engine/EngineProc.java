package com.lean.board.engine;

import android.os.Build;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 一个持久运行的引擎子进程（stdin/stdout 文本协议）。
 * 读取线程把引擎输出逐行放进阻塞队列，调用方可以带超时等待某一行，
 * 避免某个引擎卡死时把整个界面拖住。
 */
final class EngineProc {

    interface LineTest {
        boolean test(String line);
    }

    interface LineSink {
        void onLine(String line);
    }

    private static final String EOF = "\u0000__ENGINE_EOF__";

    private final Process proc;
    private final BufferedWriter stdin;
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
    private final ArrayDeque<String> tail = new ArrayDeque<>();
    private volatile boolean closed;

    EngineProc(String[] cmd, java.io.File cwd) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        if (cwd != null) pb.directory(cwd);
        pb.redirectErrorStream(true);
        proc = pb.start();
        stdin = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    synchronized (tail) {
                        tail.addLast(line);
                        if (tail.size() > 160) tail.removeFirst();
                    }
                    queue.offer(line);
                }
            } catch (IOException ignored) {
            } finally {
                closed = true;
                queue.offer(EOF);
            }
        }, "engine-reader");
        t.setDaemon(true);
        t.start();
    }

    boolean isClosed() {
        return closed;
    }

    /** 发送一行或一整段（内部可含多行）命令。 */
    synchronized void send(String text) throws IOException {
        if (closed) throw new IOException("engine closed");
        try {
            stdin.write(text);
            if (!text.endsWith("\n")) stdin.write('\n');
            stdin.flush();
        } catch (IOException e) {
            closed = true;
            throw e;
        }
    }

    /** 等待第一条满足条件的输出行；超时、进程退出或出现 ERROR 行都会抛 IOException。 */
    synchronized String waitMatch(LineTest test, long timeoutMs) throws IOException {
        return waitMatch(test, timeoutMs, null);
    }

    /** waitMatch 的带监听版本：所有不匹配的行先交给 sink（用于收集 INFO / UCI 评分行）。 */
    synchronized String waitMatch(LineTest test, long timeoutMs, LineSink sink) throws IOException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            long rem = deadline - System.currentTimeMillis();
            if (rem <= 0) throw new IOException("engine timeout");
            String line;
            try {
                line = queue.poll(rem, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }
            if (line == null) throw new IOException("engine timeout");
            if (line == EOF) {
                closed = true;
                throw new IOException("engine closed");
            }
            String s = line.trim();
            if (s.isEmpty()) continue;
            if (s.startsWith("ERROR")) throw new IOException("engine error: " + s);
            if (test.test(s)) return s;
            if (sink != null) sink.onLine(s);
        }
    }

    String waitPrefix(final String prefix, long timeoutMs) throws IOException {
        return waitMatch(new LineTest() {
            @Override
            public boolean test(String line) {
                return line.startsWith(prefix);
            }
        }, timeoutMs);
    }

    /** 丢弃队列里残留的输出（上一条命令结束后的杂项），避免被下一次请求误读。 */
    synchronized void drain() {
        queue.clear();
    }

    String tailText() {
        synchronized (tail) {
            StringBuilder sb = new StringBuilder();
            for (String s : tail) sb.append(s).append('\n');
            return sb.toString();
        }
    }

    /** 结束进程；不会阻塞等待引擎调用返回（可与 waitMatch 并发调用）。 */
    void kill() {
        closed = true;
        try {
            proc.destroy();
        } catch (Throwable ignored) {
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (!proc.waitFor(300, TimeUnit.MILLISECONDS)) proc.destroyForcibly();
            }
        } catch (Throwable ignored) {
            try {
                if (Build.VERSION.SDK_INT >= 26) proc.destroyForcibly();
            } catch (Throwable ignored2) {
            }
        }
    }
}
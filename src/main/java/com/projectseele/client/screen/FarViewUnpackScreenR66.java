package com.projectseele.client.screen;

import com.projectseele.ProjectSeele;
import com.projectseele.farview.FarViewUnpacker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Shown once before the title menu while FarViewUnpacker works. Nobody can join a world past it, and it can always be
 * left: the rows still packed stay readable, and the next start goes on from there. Both languages are drawn at once,
 * as this is the first thing a new player sees, before any language is chosen.
 */
public final class FarViewUnpackScreenR66 extends Screen
{
    private static final int BAR = 280, WHITE = 0xFFFFFF, GREY = 0xA0A0A0, ORANGE = 0xFF8C1A;

    private final Screen next;
    private final List<Path> markers;
    private FarViewUnpacker run;
    private Button leave, retry;
    private boolean leaving;

    public FarViewUnpackScreenR66(Screen next, List<Path> markers)
    {
        super(Component.literal("正在解压远景 / Unpacking the far view"));
        this.next = next;
        this.markers = markers;
    }

    @Override protected void init()
    {
        leave = addRenderableWidget(Button.builder(Component.empty(), button -> leave()).bounds(width / 2 - 100, height / 2 + 62, 200, 20).build());
        retry = addRenderableWidget(Button.builder(Component.literal("重试 / Retry"), button -> start()).bounds(width / 2 - 100, height / 2 + 86, 200, 20).build());
        buttons();
    }

    private void start()
    {
        run = new FarViewUnpacker(markers, Runtime.getRuntime().availableProcessors())
        {
            private int problems;

            @Override protected synchronized void problem(Throwable problem)
            {
                if (problems++ < 5) ProjectSeele.LOGGER.warn("Far view conversion", problem);
            }
        };
        FarViewUnpacker started = run;
        Thread thread = new Thread(() -> {
            long begun = System.nanoTime();
            ProjectSeele.LOGGER.info("Far view: converting {} to LZ4", markers);
            started.run(FarViewUnpackScreenR66.class.getClassLoader());
            ProjectSeele.LOGGER.info("Far view: {} after {} s, {} rows converted {}", started.state(), (System.nanoTime() - begun) / 1_000_000_000L,
                    started.converted(), started.failure());
        }, "SEELE far view");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
        buttons();
    }

    private boolean busy()
    {
        return run == null || run.state() == FarViewUnpacker.State.READY || run.state() == FarViewUnpacker.State.RUNNING;
    }

    private void leave()
    {
        leaving = true;
        if (run != null) run.stop();
        buttons();
    }

    private void buttons()
    {
        leave.active = !leaving;
        leave.setMessage(Component.literal(leaving ? "正在停下 / Stopping" : busy() ? "下次启动再解压 / Next time" : "进入游戏 / Continue"));
        retry.visible = !leaving && !busy();
    }

    @Override public void tick()
    {
        // The game's own loading comes first.
        if (run == null && !leaving && minecraft.getOverlay() == null) start();
        buttons();
        // Left only once the database is closed again, so a world joined next finds it free.
        if (run == null ? leaving : !busy() && (leaving || run.state() == FarViewUnpacker.State.DONE)) minecraft.setScreen(next);
    }

    /** Another screen put in front by some other way than the button. */
    @Override public void removed()
    {
        if (run != null) run.stop();
    }

    @Override public boolean shouldCloseOnEsc()
    {
        return false;
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        renderBackground(graphics);
        int y = height / 2 - 70;
        var state = run == null ? FarViewUnpacker.State.READY : run.state();
        if (state == FarViewUnpacker.State.NO_SPACE)
        {
            both(graphics, y, ORANGE, "磁盘空间不够，远景没有解压", "Not enough disk space to unpack the far view");
            both(graphics, y + 30, WHITE, "需要 " + gigabytes(run.neededBytes()) + " GB，现在剩 " + gigabytes(run.freeBytes()) + " GB",
                    "Needs " + gigabytes(run.neededBytes()) + " GB, " + gigabytes(run.freeBytes()) + " GB free");
            both(graphics, y + 60, WHITE, "可以照常游玩，只是远景加载慢一些", "You can play as it is; the far view just loads more slowly");
        }
        else if (state == FarViewUnpacker.State.FAILED)
        {
            both(graphics, y, ORANGE, "远景没有全部解压", "The far view was not fully unpacked");
            graphics.drawCenteredString(font, font.plainSubstrByWidth(run.failure(), width - 20), width / 2, y + 30, GREY);
            both(graphics, y + 60, WHITE, "可以照常游玩，只是远景加载慢一些", "You can play as it is; the far view just loads more slowly");
        }
        else
        {
            both(graphics, y, WHITE, "首次启动：正在解压远景", "First start: unpacking the far view");
            both(graphics, y + 26, GREY, "只做一次。可以跳过，跳过时远景加载慢一些", "Done once. You can skip it; the far view then loads more slowly");
            double progress = run == null ? 0 : run.progress();
            int left = width / 2 - BAR / 2, top = y + 56;
            graphics.fill(left - 1, top - 1, left + BAR + 1, top + 9, 0xFF808080);
            graphics.fill(left, top, left + BAR, top + 8, 0xFF101010);
            graphics.fill(left, top, left + (int) (BAR * progress), top + 8, 0xFF000000 | ORANGE);
            long seconds = run == null ? -1 : run.secondsLeft();
            String percent = String.format(Locale.ROOT, "%.1f%%", progress * 100);
            String clock = seconds < 0 ? "--:--" : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
            both(graphics, top + 14, WHITE, percent + "，剩余约 " + clock, percent + ", about " + clock + " left");
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void both(GuiGraphics graphics, int y, int colour, String chinese, String english)
    {
        graphics.drawCenteredString(font, chinese, width / 2, y, colour);
        graphics.drawCenteredString(font, english, width / 2, y + 11, colour == WHITE ? GREY : colour);
    }

    /** Rounded up, so "needs" is never shown as less than it is. */
    private static String gigabytes(long bytes)
    {
        return String.format(Locale.ROOT, "%.1f", Math.ceil(bytes / 1e8) / 10);
    }
}

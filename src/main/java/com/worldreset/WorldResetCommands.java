package com.worldreset;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Formatting;

public class WorldResetCommands {

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("worldreset")
                .requires(source -> !source.getMinecraftServer().isDedicated() || source.hasPermissionLevel(2))
                .executes(ctx -> showStatus(ctx.getSource()))
                .then(CommandManager.literal("status")
                        .executes(ctx -> showStatus(ctx.getSource())))
                .then(CommandManager.literal("start")
                        .executes(ctx -> {
                            WorldResetState state = WorldResetManager.getState();
                            if (state == null) {
                                ctx.getSource().sendFeedback(
                                        new LiteralText("World reset timer is not active.").formatted(Formatting.GRAY),
                                        false
                                );
                                return 0;
                            }
                            WorldResetManager.startTimer();
                            ctx.getSource().sendFeedback(
                                    new LiteralText("World reset timer started! Next reset in "
                                            + WorldResetManager.formatTime(state.remainingTicks) + ".")
                                            .formatted(Formatting.GREEN),
                                    true
                            );
                            return 1;
                        }))
                .then(CommandManager.literal("stop")
                        .executes(ctx -> {
                            WorldResetManager.stopTimer();
                            ctx.getSource().sendFeedback(
                                    new LiteralText("World reset timer stopped and reset.").formatted(Formatting.YELLOW),
                                    true
                            );
                            return 1;
                        }))
                .then(CommandManager.literal("interval")
                        .then(CommandManager.argument("minutes", FloatArgumentType.floatArg(0.1f))
                                .executes(ctx -> {
                                    float minutes = FloatArgumentType.getFloat(ctx, "minutes");
                                    WorldResetManager.setIntervalMinutes(minutes);
                                    WorldResetState state = WorldResetManager.getState();
                                    String extra = (state != null && !state.started)
                                            ? " Run /worldreset start to begin."
                                            : "";
                                    ctx.getSource().sendFeedback(
                                            new LiteralText("World reset interval set to "
                                                    + formatMinutes(minutes) + " minute(s)." + extra)
                                                    .formatted(Formatting.GREEN),
                                            true
                                    );
                                    return 1;
                                })))
                .then(CommandManager.literal("settime")
                        .then(CommandManager.argument("seconds", IntegerArgumentType.integer(1))
                                .executes(ctx -> {
                                    int seconds = IntegerArgumentType.getInteger(ctx, "seconds");
                                    WorldResetManager.setRemainingSeconds(seconds);
                                    WorldResetState state = WorldResetManager.getState();
                                    String extra = (state != null && !state.started)
                                            ? " Run /worldreset start to begin."
                                            : "";
                                    ctx.getSource().sendFeedback(
                                            new LiteralText("Time until next world reset set to "
                                                    + WorldResetManager.formatTime(seconds * 20) + "." + extra)
                                                    .formatted(Formatting.GREEN),
                                            true
                                    );
                                    return 1;
                                })))
                .then(CommandManager.literal("pause")
                        .executes(ctx -> {
                            WorldResetState state = WorldResetManager.getState();
                            if (state == null || !state.started) {
                                ctx.getSource().sendFeedback(
                                        new LiteralText("Timer is not running. Use /worldreset start to begin.")
                                                .formatted(Formatting.YELLOW),
                                        false
                                );
                                return 0;
                            }
                            WorldResetManager.setPaused(true);
                            ctx.getSource().sendFeedback(
                                    new LiteralText("World reset timer paused.").formatted(Formatting.YELLOW),
                                    true
                            );
                            return 1;
                        }))
                .then(CommandManager.literal("resume")
                        .executes(ctx -> {
                            WorldResetState state = WorldResetManager.getState();
                            if (state == null || !state.started) {
                                ctx.getSource().sendFeedback(
                                        new LiteralText("Timer has not been started. Use /worldreset start to begin.")
                                                .formatted(Formatting.YELLOW),
                                        false
                                );
                                return 0;
                            }
                            WorldResetManager.setPaused(false);
                            ctx.getSource().sendFeedback(
                                    new LiteralText("World reset timer resumed.").formatted(Formatting.GREEN),
                                    true
                            );
                            return 1;
                        }))
                .then(CommandManager.literal("now")
                        .executes(ctx -> {
                            ctx.getSource().sendFeedback(
                                    new LiteralText("Starting immediate world reset...").formatted(Formatting.GOLD),
                                    true
                            );
                            WorldResetManager.triggerReset(ctx.getSource().getMinecraftServer());
                            return 1;
                        }))
                .then(CommandManager.literal("hud")
                        .then(CommandManager.literal("on")
                                .executes(ctx -> {
                                    WorldResetMod.CONFIG.showHud = true;
                                    WorldResetMod.CONFIG.save();
                                    ctx.getSource().sendFeedback(
                                            new LiteralText("World reset timer HUD enabled.").formatted(Formatting.GREEN),
                                            false
                                    );
                                    return 1;
                                }))
                        .then(CommandManager.literal("off")
                                .executes(ctx -> {
                                    WorldResetMod.CONFIG.showHud = false;
                                    WorldResetMod.CONFIG.save();
                                    ctx.getSource().sendFeedback(
                                            new LiteralText("World reset timer HUD disabled.").formatted(Formatting.YELLOW),
                                            false
                                    );
                                    return 1;
                                })))
        );
    }

    private static int showStatus(ServerCommandSource source) {
        WorldResetState state = WorldResetManager.getState();
        if (state == null) {
            source.sendFeedback(new LiteralText("World reset timer is not active.").formatted(Formatting.GRAY), false);
            return 0;
        }

        String status;
        Formatting statusColor;
        if (!state.started) {
            status = "STOPPED (run /worldreset start)";
            statusColor = Formatting.GRAY;
        } else if (state.paused) {
            status = "PAUSED";
            statusColor = Formatting.YELLOW;
        } else {
            status = "RUNNING";
            statusColor = Formatting.GREEN;
        }

        source.sendFeedback(
                new LiteralText("=== Timed World Reset ===")
                        .formatted(Formatting.GOLD, Formatting.BOLD),
                false
        );
        source.sendFeedback(
                new LiteralText("Status: ").formatted(Formatting.GRAY)
                        .append(new LiteralText(status).formatted(statusColor)),
                false
        );
        source.sendFeedback(
                new LiteralText("Time remaining: ").formatted(Formatting.GRAY)
                        .append(new LiteralText(WorldResetManager.formatTime(state.remainingTicks)).formatted(Formatting.WHITE)),
                false
        );
        source.sendFeedback(
                new LiteralText("Interval: ").formatted(Formatting.GRAY)
                        .append(new LiteralText(formatMinutes(WorldResetMod.CONFIG.intervalMinutes) + " min").formatted(Formatting.WHITE)),
                false
        );
        source.sendFeedback(
                new LiteralText("Completed resets: ").formatted(Formatting.GRAY)
                        .append(new LiteralText(String.valueOf(state.resetCount)).formatted(Formatting.WHITE)),
                false
        );
        return 1;
    }

    private static String formatMinutes(double value) {
        if (value == Math.floor(value)) {
            return String.valueOf((long) value);
        }
        return String.format("%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}

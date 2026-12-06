package dev.bettercoppergolemsorting.client;

/**
 * Client-side bridge for the one-hand tool-use state stored on {@code CopperGolemRenderState}.
 *
 * <p>The renderer computes a continuous 0..1 progress from a client-side start time; the model then
 * swings the offhand arm directly, without a keyframe animation timer.
 */
public interface ToolUseRenderState {
    void bettercoppergolemsorting$setToolUseTicks(int ticks);

    int bettercoppergolemsorting$getToolUseTicks();

    void bettercoppergolemsorting$setToolUseProgress(float progress);

    float bettercoppergolemsorting$getToolUseProgress();
}

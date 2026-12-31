package studio.bloodshot.render;

import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import studio.bloodshot.render.IRenderEvents;

/** specs/001-android-film-studio/contracts/render-worker.md. Work is done one piece at a time, in order. */
interface IRenderWorker {
    /** Loads one revision of a film. Answers with ok, and a code and detail if it isn't. */
    Bundle prepare(String projectDir, String revision, in Bundle config, IRenderEvents events);
    /** Draws a frame into [picture] as PNG, no larger than width x height. 0 keeps the film's size. Ends in done or failed with index -1. */
    oneway void still(int frame, int width, int height, in ParcelFileDescriptor picture);
    /** Draws and encodes [from, to) into renders/<jobId>/<index>, inside the film's folder. */
    oneway void segment(String jobId, int index, int from, int to, in Bundle spec);
    void pause();
    void resume();
    /** Drops the work in hand and everything waiting. */
    void cancel();
    /** 0: when convenient. 1 or more: now. An idle worker frees its memory by ending its process. */
    void trim(int level);
}

package studio.bloodshot.render;

oneway interface IRenderEvents {
    /** Frames of the current segment that are drawn, and the speed. */
    void progress(int frame, float fps);
    void done(int index, String sha256, int frames);
    /** gpu_lost, gpu_mismatch, encoder, out_of_memory, disk_full, missing_media, engine, or cancelled. */
    void failed(int index, String code, String detail);
}

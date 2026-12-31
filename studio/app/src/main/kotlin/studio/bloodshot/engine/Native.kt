package studio.bloodshot.engine

/** The engine as a library in this process. See engine/jni/bridge.c. */
object Native {
    init { System.loadLibrary("bloodshot_jni") }

    /** Runs the timeline tool (0) or renderer (1). What it prints goes to the file [out]. Returns its exit code. */
    external fun run(tool: Int, args: Array<String>, out: String): Int

    /** Draws in this process whenever render-client asks through the socket [name]. */
    external fun serve(name: String): Boolean
}

package ai.orbitdrive.agent.brain

/**
 * Bundled runtime loader: loads 16 KB-aligned liblitertlm_jni.so directly from the APK
 * via System.loadLibrary("litertlm_jni") — never dynamic path loading.
 */
internal object NativeRuntimeLoader {
    fun loadDownloaded(path: String) {
        throw UnsupportedOperationException("Dynamic runtime loading is disabled in this build: $path")
    }
}

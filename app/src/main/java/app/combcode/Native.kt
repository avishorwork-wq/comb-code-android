package app.combcode
object Native {
    init { System.loadLibrary("combcore") }
    external fun version(): String
    external fun lastError(): String
    external fun capacity(size: Int, ecc: Int, mode: Int): Int
    external fun encode(payload: ByteArray, size: Int, ecc: Int, mode: Int, scale: Int): IntArray?
}

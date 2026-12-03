package app.combcode
object Native { init { System.loadLibrary("combcore") }; external fun version(): String }

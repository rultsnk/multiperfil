package com.wrs.multiperfil.web

/**
 * Un host por slot. Cada uno está declarado en el manifiesto con su propio
 * android:process, así el WebView de cada slot vive en un proceso distinto
 * con su propio directorio de datos (cookies y storage aislados de verdad).
 */
class Slot0Activity : WebSlotActivity() { override val fixedSlot = 0 }
class Slot1Activity : WebSlotActivity() { override val fixedSlot = 1 }
class Slot2Activity : WebSlotActivity() { override val fixedSlot = 2 }
class Slot3Activity : WebSlotActivity() { override val fixedSlot = 3 }
class Slot4Activity : WebSlotActivity() { override val fixedSlot = 4 }
class Slot5Activity : WebSlotActivity() { override val fixedSlot = 5 }

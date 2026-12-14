package id.musenatix.pro.slots

class Acc1Activity : BaseAccountSlotActivity() { override val slotNumber = 1 }
class Acc2Activity : BaseAccountSlotActivity() { override val slotNumber = 2 }
class Acc3Activity : BaseAccountSlotActivity() { override val slotNumber = 3 }
class Acc4Activity : BaseAccountSlotActivity() { override val slotNumber = 4 }
class Acc5Activity : BaseAccountSlotActivity() { override val slotNumber = 5 }
class Acc6Activity : BaseAccountSlotActivity() { override val slotNumber = 6 }
class Acc7Activity : BaseAccountSlotActivity() { override val slotNumber = 7 }
class Acc8Activity : BaseAccountSlotActivity() { override val slotNumber = 8 }
class Acc9Activity : BaseAccountSlotActivity() { override val slotNumber = 9 }
class Acc10Activity : BaseAccountSlotActivity() { override val slotNumber = 10 }

object SlotLauncher {
    fun activityClassFor(slot: Int): Class<out BaseAccountSlotActivity> = when (slot) {
        1 -> Acc1Activity::class.java
        2 -> Acc2Activity::class.java
        3 -> Acc3Activity::class.java
        4 -> Acc4Activity::class.java
        5 -> Acc5Activity::class.java
        6 -> Acc6Activity::class.java
        7 -> Acc7Activity::class.java
        8 -> Acc8Activity::class.java
        9 -> Acc9Activity::class.java
        else -> Acc10Activity::class.java
    }
}

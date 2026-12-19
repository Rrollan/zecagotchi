package com.solagotchi

/** Permanent milestones use the existing lifetime XP. Daily tasks and prices never set age. */
internal enum class Growth(val xp:Int, val shape:Float, private val ru:String, private val en:String) {
    HATCHLING(0,0f,"Малыш","Hatchling"),
    SEEKER(25,.42f,"Искатель","Explorer"),
    SCOUT(100,.74f,"Следопыт","Scout"),
    GUARDIAN(300,1f,"Хранитель","Guardian");

    fun title(russian:Boolean)=if(russian) ru else en
    val next get()=entries.getOrNull(ordinal+1)
    fun remaining(total:Int)=next?.let { (it.xp-total.coerceAtLeast(0)).coerceAtLeast(0) } ?: 0
    fun progress(total:Int)=next?.let { ((total.coerceAtLeast(0)-xp).toFloat()/(it.xp-xp)).coerceIn(0f,1f) } ?: 1f

    companion object {
        fun at(total:Int)=entries.last { total>=it.xp || it==HATCHLING }
        fun bodyWidth(shape:Float)=.69f+.31f*shape
        fun bodyHeight(shape:Float)=.54f+.46f*shape
        fun head(shape:Float)=.91f+.09f*shape
    }
}

/** Independent curves for the skull, limbs and adult markings. The Scout is the reference mesh. */
internal object PipAge {
    fun baby(shape: Float) = 1f - GeckoPose.ease(0f, Growth.SEEKER.shape, shape)
    fun young(shape: Float) = 1f - GeckoPose.ease(Growth.SEEKER.shape, Growth.SCOUT.shape, shape)
    fun adult(shape: Float) = GeckoPose.ease(Growth.SCOUT.shape, Growth.GUARDIAN.shape, shape)
    fun hip(shape: Float) = 1.17f - .17f * young(shape) - .22f * baby(shape) + .18f * adult(shape)
    fun spine(shape: Float) = .984f - .14f * young(shape) - .185f * baby(shape) + .09f * adult(shape)
    fun head(shape: Float) = 1.01f + .067f * young(shape) + .103f * baby(shape) - .062f * adult(shape)
    fun tail(shape: Float) = .99f - .181f * young(shape) - .26f * baby(shape) + .095f * adult(shape)
    fun chinOffset(shape: Float) = .132f*baby(shape)+.057f*young(shape)-.109f*adult(shape)
    fun pinOffset(shape: Float) = -.093f*young(shape)-.135f*baby(shape)
    fun stride(shape: Float) = 1f + .12f * young(shape) + .19f * baby(shape) - .14f * adult(shape)
}

/** Shared timing for the unlock on Home and the non-mutating stage viewer. */
internal object GrowthBeat {
    const val length = 1.46f
    const val gap = 2.36f
    const val intro = 1.18f
    const val total = intro + 3 * gap
    fun shape(from:Float, to:Float, phase:Float) =
        from + (to-from) * GeckoPose.ease(.163f,.459f,phase)
    fun hop(phase:Float) = .047f * GeckoPose.pulse(phase,.19f,.335f,.361f,.525f)
    fun step(seconds:Float) = ((seconds-intro+.001f)/gap).toInt().coerceIn(0,2)
    fun phase(seconds:Float) =
        ((seconds-intro-step(seconds)*gap)/length).let { if(it in 0f..1f) it else -1f }
    fun at(seconds:Float):Float {
        if (seconds<intro) return 0f
        val index=step(seconds)
        return shape(Growth.entries[index].shape,Growth.entries[index+1].shape,
            (seconds-intro-index*gap)/length)
    }
    fun stageAt(shape:Float) = when {
        shape < Growth.SEEKER.shape*.5f -> Growth.HATCHLING
        shape < (Growth.SEEKER.shape+Growth.SCOUT.shape)*.5f -> Growth.SEEKER
        shape < (Growth.SCOUT.shape+Growth.GUARDIAN.shape)*.5f -> Growth.SCOUT
        else -> Growth.GUARDIAN
    }
}

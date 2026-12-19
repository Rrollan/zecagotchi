package com.solagotchi

import kotlin.math.*

internal object OuterIsles {
    val names=listOf("Coral Keys","Moon Grove","Snowcap")
    val intro=listOf("Wake the giant clam","Visit the moon tree","Find the lost hat")
    val hint=listOf("Boba lost three pearls","Mochi’s lights escaped","Tobi needs a snow buddy")
    val hunt=listOf("Pop the bubbles","Catch the fireflies","Roll a snowball")
    val how=listOf("Jump or tap a pearl","Chase the golden glow","Run through the snow")
    val deliver=listOf("Return to Boba","Fly back to Mochi","Stack the snow")
    val success=listOf("Pearls returned!","Moon tree aglow!","Frosty is ready!")
    val interactive=listOf("Tap the clam!","Wake the moon tree!","Let’s build a snowman!")
    val cheer=listOf("Jump for the pearls!","Chase the fireflies!","Roll snow to the scarf!")
    val colors=listOf(0xff746d,0x795af6,0x388bea)
    // The widest orbit is smaller than the pickup radius, so a tap remains
    // valid until Pip arrives even when the firefly changes direction.
    fun firefly(j:Int,time:Float)=Isles.echoes[j].plus(.135f*sin(2.6f*time+j*2f),.084f*cos(2.1f*time+j))
}
internal fun islandName(i:Int,outer:Boolean)=if(outer)OuterIsles.names[i] else Inlet.entries[i].title

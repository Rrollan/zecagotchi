package com.solagotchi

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWErrorCallback
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL33C.*
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.*

internal class Renderer {
    private val mesh=glGenVertexArrays()
    val cove=TideStudio()
    private val pip=LimeModel(Stage.resources)
    private val actor=Performance()
    var pet=Pet()
    fun hero(look:Pet,pose:LimePose,x:Int,feet:Int,span:Int){
        glBindVertexArray(mesh)
        glViewport(x-span/2,feet-(span*(1f-Sole)).roundToInt(),span,span)
        glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LESS);glDisable(GL_BLEND);glDisable(GL_CULL_FACE)
        glClear(GL_DEPTH_BUFFER_BIT)
        pip.draw(look,pose,actor.at(pose),false)
    }
    fun buddy(x:Int,y:Int,size:Int,pose:TidePose){
        glBindVertexArray(mesh)
        glViewport(x-size/2,y-size/2,size,size)
        cove.draw(size,size,pose.copy(portrait=true))
    }
    fun habitat(w:Int,h:Int,pose:TidePose) {
        glBindVertexArray(mesh)
        glEnable(GL_SCISSOR_TEST);glScissor(0,0,w,h)
        cove.draw(w,h,pose)
        glDisable(GL_SCISSOR_TEST)
    }
    fun draw(game:IslandWalk,w:Int,h:Int){
        game.viewport(h.toFloat()/w,6.15f)
        val f=game.frame()
        glBindVertexArray(mesh)
        cove.draw(w,h,TidePose(3,game.time,unlocked=2,walk=f))
        val hop=(f.air*.62f+abs(sin(f.stride))*f.speed*.047f)*10f/f.width
        val span=(w*cove.heroSize*.1f).roundToInt()
        val pose=LimePose(game.time,Mood.SUN,if(f.cheer>.01f)Move.WIN else Move.IDLE,
            1f-f.cheer,0f,f.yaw,Growth.at(pet.xp).shape,running=f.speed>.09f || f.air>.02f,
            cadence=f.stride,flight=f.air,landing=f.landing)
        glViewport((w*(.5f+cove.heroX*.1f)-span*.5f).roundToInt(),
            (h*.5f+(cove.heroY+hop)*w*.1f-span*(1f-Sole)).roundToInt(),span,span)
        glClear(GL_DEPTH_BUFFER_BIT)
        pip.draw(pet,pose,actor.at(pose),false)
    }
}
internal fun shot(name:String,w:Int,h:Int,alpha:Boolean=false){
    val px=IntArray(w*h)
    glReadPixels(0,0,w,h,GL_BGRA,GL_UNSIGNED_BYTE,px)
    val img=BufferedImage(w,h,if(alpha)BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
    for(y in 0 until h)img.setRGB(0,y,w,1,px,(h-y-1)*w,w)
    ImageIO.write(img,"png",File(name+".png"))
    check(glGetError()==GL_NO_ERROR)
}
fun main(args:Array<String>){
    if(args.size==2 && args.first() in listOf("--write-test","--read-test")){
        progressCheck(args[1],args.first()=="--write-test")
        return
    }
    GLFWErrorCallback.createPrint(System.err).set()
    check(glfwInit())
    glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,4)
    glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,1)
    glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE)
    glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT,GLFW_TRUE)
    glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
    glfwWindowHint(GLFW_SAMPLES,4)
    val window=glfwCreateWindow(1180,736,"Zecagotchi",0,0)
    check(window!=0L)
    try {
        glfwMakeContextCurrent(window)
        GL.createCapabilities()
        glfwSwapInterval(1)
        val r=Renderer()
        if("--models" in args){
            for(i in 0..8){
                r.cove.study(if(i<6)0 else 1,i%6,0f,0f,240)
                shot("/tmp/model16-"+i,240,240,true)
            }
            return
        }
        if("--assets" in args || "--thumbnails" in args){
            export(r, "--thumbnails" in args)
            return
        }
        val play=Play(window,r,"--check" in args)
        if("--check" in args)play.smoke() else play.run()
    } finally {
        glfwDestroyWindow(window);glfwTerminate()
    }
}
private fun export(renderer:Renderer, thumbs:Boolean){
    val ids=listOf("Mango","Lumi","Puff","Boba","Mochi","Tobi")
    val shores=listOf("Coral-Keys","Moon-Grove","Snowcap")
    val res="app/src/main/res/drawable-nodpi/"
    val dest=File("../delivery/BuildZcash/Island-Art")
    val angles=listOf("Front" to (0f to 0f),"Back" to (180f to 0f),"Left" to (90f to 0f),
        "Right" to (-90f to 0f),"Top" to (0f to 90f),"Bottom" to (0f to -90f))
    for(type in 0..2)for(i in 0..if(type==0)5 else 2){
        val path=File(dest,when(type){0->"Eggs/"+ids[i];1->"Friends/"+ids[i+3];else->"Islands/"+shores[i]})
        path.mkdirs()
        if(!thumbs)for((key,angle) in angles){
            renderer.cove.study(type,i,angle.first,angle.second,704)
            shot(File(path,key).path,704,704,true)
        }
        if(type!=2){
            renderer.cove.study(type,i,-12f,6f,256)
            shot(res+(if(type==0)"shell_" else "wild_")+i,256,256,true)
        }
    }
    for(i in 0..5){
        val g=IslandWalk(i%3,2)
        if(i>2)g.offshore()
        repeat(12){g.tick(.10f)}
        renderer.draw(g,312,252)
        shot(res+"sail_"+i,312,252)
    }
}

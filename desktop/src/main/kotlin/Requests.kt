package com.solagotchi

import org.lwjgl.glfw.GLFW.*
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

internal object Qr {
    fun make(uri:String):BufferedImage{
        val bits=MultiFormatWriter().encode(uri,BarcodeFormat.QR_CODE,300,300)
        val image=BufferedImage(bits.width,bits.height,BufferedImage.TYPE_INT_RGB)
        for(y in 0 until bits.height)for(x in 0 until bits.width)
            image.setRGB(x,y,if(bits[x,y])0x231a3a else white)
        return image
    }
    fun read(f:File):String{
        require(f.isFile && f.length() in 1..16_000_000)
        val img=ImageIO.createImageInputStream(f).use{s->
            val reader=ImageIO.getImageReaders(s).next()
            try{
                reader.input=s
                require(reader.getWidth(0).toLong()*reader.getHeight(0) in 1..16_000_000)
                reader.read(0)
            }finally{reader.dispose()}
        }
        val w=img.width;val h=img.height
        val source=RGBLuminanceSource(w,h,img.getRGB(0,0,w,h,null,0,w))
        return com.google.zxing.qrcode.QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }
}
internal class Requests(private val window:Long){
    private val values=arrayOf("","0.001","")
    private val greetings=listOf("Mango sends a beach hug!","Lumi sends a little starlight!","Puff sends a wave from Beacon Hill!")
    private var mode=0
    private var field=0
    private var gift=0
    private var issue=""
    private var q:ZecRequest?=null
    private var image:BufferedImage?=null
    private var offset=0
    private var status=""
    fun reset(tab:Int=0){
        mode=tab;field=0;values[0]="";values[1]="0.001";values[2]=""
        issue="";q=null;status="";image=null;offset=0
    }
    fun type(s:String){
        if(field<0 || q!=null)return
        val t=values[field]+s
        if(t.length>listOf(if(mode==0)1800 else 800,17,120)[field] || t.any{it.isISOControl()}) {
            issue="Input too long or contains a line break.";return
        }
        issue="";values[field]=t
    }
    fun importFile(f:File){
        reset()
        val raw=runCatching{Qr.read(f)}.getOrNull()
        if(raw==null){issue="Drop a clear QR image under 16 MB.";return}
        if(ZecRequest.isTestAddress(raw)){reset(1);values[0]=raw;field=1}
        else{values[0]=raw.take(1801);review()}
    }
    private fun paste(){
        val s=glfwGetClipboardString(window)?.trim() ?: return
        values[field]="";type(s)
    }
    fun key(k:Int,mods:Int):Boolean{
        if(q!=null){
            if(k==GLFW_KEY_ESCAPE){q=null;status="";offset=0;return true}
            if(k==GLFW_KEY_LEFT || k==GLFW_KEY_RIGHT){offset=(offset+if(k==GLFW_KEY_LEFT)-1 else 1).coerceIn(0,last());return true}
            return false
        }
        when(k){
            GLFW_KEY_BACKSPACE->values[field]=values[field].dropLast(1)
            GLFW_KEY_DELETE->values[field]=""
            GLFW_KEY_TAB->field=(field+1)%listOf(1,3,2)[mode]
            GLFW_KEY_ENTER->review()
            GLFW_KEY_V->if(mods and (GLFW_MOD_CONTROL or GLFW_MOD_SUPER)!=0)paste()
            else->return false
        }
        return true
    }
    private fun review(){
        try{
            val r=if(mode==0)ZecRequest.parse(values[0]) else {
                val amount=values[1]
                require(amount.matches(Regex("[0-9]{1,8}([.][0-9]{1,8})?"))){"Enter TAZ with at most 8 decimal places."}
                ZecRequest(values[0].trim(),amount.toBigDecimal().movePointRight(8).longValueExact(),
                    if(mode==2)greetings[gift] else values[2])
            }
            image=Qr.make(r.uri);q=r;issue="";offset=0
        }catch(e:IllegalArgumentException){issue=e.message ?: "Check your request."}
        catch(_:Exception){issue="Unable to read this request."}
    }
    private fun lines()=q!!.address.chunked(38)+listOf("Memo")+q!!.memo.ifBlank{"No memo"}.chunked(38)
    private fun last()=(lines().size-8).coerceAtLeast(0)/8
    private fun openWallet(r:ZecRequest){
        if(r.address==PracticeReceiver || mode==1)return
        val cmd=when{
            System.getProperty("os.name").startsWith("Mac")->listOf("/usr/bin/open",r.uri)
            System.getProperty("os.name").startsWith("Windows")->listOf("rundll32.exe","url.dll,FileProtocolHandler",r.uri)
            else->listOf("xdg-open",r.uri)
        }
        status=try{
            val p=ProcessBuilder(cmd).start()
            if(p.waitFor(700,java.util.concurrent.TimeUnit.MILLISECONDS) && p.exitValue()!=0)"No wallet found. Scan with your phone."
            else "Check your wallet to continue."
        }catch(_:Exception){"No wallet found. Scan with your phone."}
    }
    fun draw(d:Desk)=with(d){
        text("Zcash",44,151,40)
        box(207,116,115,39,0xffedb9);text("TESTNET",265,142,17,ink,101,true)
        val r=q
        if(r!=null){
            card(44,190,396,485)
            g.drawImage(image,92,215,null)
            text(r.amount+" TAZ",243,560,31,ink,360,true)
            button("Copy request",72,591,340,lilac){glfwSetClipboardString(window,r.uri);status="Copied to clipboard."}
            text("Review recipient",486,225,29)
            lines().drop(offset*8).take(8).forEachIndexed{i,line->text(line,487,267+i*27,20,if(line=="Memo")purple else ink,605,soft=true)}
            if(last()>0){
                button("Previous",489,478,129,lilac,40){offset=maxOf(0,offset-1)}
                text(""+(offset+1)+" / "+(last()+1),642,505)
                button("More",740,478,130,lilac,40){offset=minOf(last(),offset+1)}
            }
            val practice=r.address==PracticeReceiver
            text(when{practice->"Practice only. Never send funds here.";mode==1->"Share the QR with the sender.";else->"Review the address and memo again in your wallet."},488,565,20,muted,628)
            button("Edit",489,588,126,lilac){q=null;status="";offset=0}
            if(!practice && mode!=1 && offset==last())button("Open external wallet",641,588,359,gold){openWallet(r)}
            text(status,489,684,20,purple,620)
        }else{
            listOf("Check","Request","Gift").forEachIndexed{i,s->
                button(s,45+213*i,190,196,if(mode==i)purple else lilac){reset(i)}
            }
            val labels=if(mode==0)listOf("Zcash request link") else listOf(if(mode==1)"Your testnet address" else "Friend’s testnet address","Amount in TAZ","Memo (optional)").take(if(mode==1)3 else 2)
            labels.forEachIndexed{i,s->
                val y=291+i*97
                text(s,47,y,19,muted)
                box(44,y+11,506,54,if(field==i)purple else 0xe5dded,16)
                box(46,y+13,502,50,white,14)
                val v=values[i]
                text((if(v.length>39)"…"+v.takeLast(38) else v)+(if(field==i) "|" else ""),60,y+45,18,ink,478,soft=true)
                zone(44,y+11,506,54){field=i}
                button("Paste",561,y+11,104,lilac,49){field=i;paste()}
            }
            if(mode==2)names.take(3).forEachIndexed{i,s->
                button(s,45+i*212,485,193,if(gift==i)purple else lilac,45){gift=i}
            }
            if(mode==2)text(greetings[gift],46,566,19,muted)
            if(mode==0){
                text("Or drag a QR image into this window.",46,404,22,muted)
                button("Try a practice request",45,448,303,lilac){values[0]=ZecRequest(PracticeReceiver,120000,"PIP-123").uri;review()}
            }
            text(issue,46,598,18,0xba3357,627)
            button(if(mode==1)"Create request" else "Review",45,623,619,gold){review()}
            pic("pip_stories",723,185,406,301,26,if(mode==2)8 else 7)
            text("Test coins only",724,538,27)
            paragraph("Use a shielded testnet address. Review requests locally. Only your external wallet can approve a transfer.",724,579,399,20,muted)
        }
    }
}

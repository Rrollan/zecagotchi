"""Reuse the Android renderer with a desktop GL binding. No Android runtime."""
from pathlib import Path
from PIL import Image
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
import re, shutil
base=Path('../app/src/main')
src=base/'java/com/solagotchi'
out=Path('build/port/src')
res=Path('build/port/res')
for folder in (out,res):
    folder.mkdir(exist_ok=True, parents=True)
for name in ('TideStudio','TideSurface','LimeModel','Growth','IslandTerrain','FriendRig','PipPerformance'):
    t=(src/(name+'.kt')).read_text()
    t=t.replace('import android.opengl.GLES30.*','import org.lwjgl.opengl.GL33C.*')
    t=re.sub('^import android.*\n|^ *android.util.Log.i.*\n','',t,flags=re.M)
    t=t.replace('bitmap.recycle()', 'bitmap.flush()').replace('BitmapFactory.decodeStream','javax.imageio.ImageIO.read').replace('.webp"','.png"')
    t=t.replace('if(data.remaining()<20)return','check(data.remaining()>=20){"Instance buffer full: $cap"}')
    t=t.replace('#version 300 es' ,'#version 330 core')
    t=re.sub(r'precision (highp|mediump|lowp) \w+;|\b(highp|mediump|lowp) +','',t)
    # On desktop, portraits render directly on the pet stage after its background.
    if name=='TideStudio':
        t=t.replace('glViewport(0,0,w,h);','if(!s.portrait)glViewport(0,0,w,h);',1)
        t=t.replace('glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)','glClear(if(s.portrait)GL_DEPTH_BUFFER_BIT else GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)',1)
    (out/(name+'.kt')).write_text(t)
def extract(name, expr):
    return re.search(expr,(src/(name+'.kt')).read_text(),re.S|re.M).group(0)
(out/'Poses.kt').write_text('\n'.join(['package com.solagotchi','import kotlin.math.*',extract('World','^enum class Mood [^\\n]+'),extract('World','^enum class Move [^\\n]+'),
    extract('SceneMotion','^internal const val Sole [^\\n]+'),extract('SceneMotion','^internal fun bodyScale[^\\n]+'),
    extract('LimeLayer',r'internal data class LimePose\(.*?\)'),
    'internal object GeckoPose {',extract('GeckoPose',r'    fun ease\(.*?    fun spin[^\n]+'),'}']))
for asset in (base/'assets').rglob('*'):
    if asset.is_file():
        dest=res/asset.relative_to(base/'assets')
        dest.parent.mkdir(exist_ok=True, parents=True)
        if asset.suffix=='.webp': Image.open(asset).save(dest.with_suffix('.png'))
        else: shutil.copy(asset,dest)
for weight in (750,950):
    font=TTFont(base/'res/font/nunito.ttf')
    instantiateVariableFont(font,{'wght':weight},inplace=True)
    font.save(res/f'nunito{weight}.ttf')
for icon in (base/'res/drawable-nodpi').glob('buddy_*.webp'):
    Image.open(icon).save(res/(icon.stem+'.png'))
for prefix in ('wild_','shell_','sail_'):
    for icon in (base/'res/drawable-nodpi').glob(prefix+'*.png'):
        shutil.copy(icon,res)
for wav in (base/'res/raw').glob('park_note*.wav'):
    shutil.copy(wav,res)

# Portable domain code lives with the Android presentations. Keep UI dependencies out of the port.
def part(name,begin='',end=None):
    text=(src/(name+'.kt')).read_text()
    text=text[text.index(begin):]
    return text if end is None else text[:text.index(end)]
def port(name,s):
    (out/(name+'.kt')).write_text(s.strip()+'\n')
port('ZecRequest',part('ZecRequest'))
port('JournalRules','package com.solagotchi\nimport java.time.LocalDate\n'+
    part('World','data class Pet(','// The replay sheet')+
    part('DropCollection','internal const val DropGoal','internal class DropStore(').replace('Color','Swatch')+
    '\ninternal data class Swatch(val argb: Long)\n'+
    part('Postcard','internal enum class Postcard','@Suppress')+'}\n'+
    extract('Postcard',r'internal fun postcard\(.*?\n}')+'\n'+
    part('AdventureBook','internal data class Chapter','internal data class Ticket'))
port('RushRun',re.sub('^import android.*\n','',part('RushRun','','internal class RushSession'),flags=re.M)+'\n'+
    extract('SceneMotion',r'internal class TerraceSpring.*?\n}'))
# This edition has no market wind. StarRound already supports its absence.
port('StarRound',part('StarRound','','internal class StarWind').rstrip()+'\n'+
    'internal interface StarWind { fun direction(hour:Int):Float; fun bonus(hour:Int):Boolean }\n'+part('StarRound','internal class Drop('))
for art in ['cheeky_badge','cove_day','cove_night','cove_feed','cove_play','cove_drops','quest_toys','rush_bay','rush_props','star_lagoon','pip_editions','pip_stories']:
    icon=next((base/'res').glob('*/'+art+'.*'))
    if icon.suffix=='.png': shutil.copy(icon,res)
    else: Image.open(icon).save(res/(art+'.png'))

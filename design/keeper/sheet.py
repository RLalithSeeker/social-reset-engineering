"""python sheet.py -> sheet.png: the standing Keeper large and small, on three backgrounds, and the other poses."""
from PIL import Image,ImageDraw,ImageFont
M=str(__import__('pathlib').Path(__file__).resolve().parent)+'/'
src=open(M+'onlight.py').read(); exec(src[src.index('from PIL import ImageDraw'):src.index('ps=sys')])
f=ImageFont.truetype('C:/Windows/Fonts/seguisb.ttf',30); bg='#F6F1EA'; ink='#4A1226'
def on(p,h,c=bg):
    im=Image.open(M+f'out/{p}.png').convert('RGBA').resize((h,h),Image.LANCZOS); b=Image.new('RGBA',im.size,c); b.alpha_composite(shadow(im)); b.alpha_composite(im); return b.convert('RGB')
S=Image.new('RGB',(1800,1300),bg); d=ImageDraw.Draw(S)
S.paste(on('idle',760),(0,-20))
for i,(c,n) in enumerate((('#14808A','Block'),('#FFC53D','Pass'),('#D9F1EE','Day'))): S.paste(on('idle',320,c),(760+i*340,60)); d.text((760+i*340,390),n,font=f,fill=ink)
for z,x in ((200,760),(120,1100),(72,1340)): S.paste(on('idle',z),(x,460+(200-z)//2)); d.text((x+z,540),f'{z} px',font=f,fill='#8a6a60')
for i,(p,n) in enumerate((('hug','Holds the app'),('listen','Listens'),('sleep','Hold, asleep'),('open','Unlocked'))): S.paste(on(p,450),(i*450,730)); d.text((i*450+40,1200),n,font=f,fill=ink)
S.save(M+'sheet.png')

HERE=__import__('pathlib').Path(__file__).resolve().parent
"""python onlight.py pose [pose..] -> out/view.jpg: renders on the light background"""
import sys
from PIL import Image
from PIL import ImageDraw,ImageFilter
def shadow(im):
    """A soft contact shadow under the feet, as the app draws it."""
    l,t,r,bt=im.getchannel('A').point(lambda v:255*(v>60)).getbbox(); w=r-l; s=Image.new('RGBA',im.size,(90,40,30,0)); d=ImageDraw.Draw(s)
    d.ellipse((l+w*.12,bt-w*.05,r-w*.12,bt+w*.03),fill=(90,40,30,120)); s=s.filter(ImageFilter.GaussianBlur(w*.03)); return s
ps=sys.argv[1:]; H=900 if len(ps)<3 else 640
ims=[]
for p in ps:
    im=Image.open(f'{HERE}/out/{p}.png').convert('RGBA'); im=im.resize((int(im.width*H/im.height),H))
    b=Image.new('RGBA',im.size,'#F6F1EA'); sh=shadow(im); b.alpha_composite(sh); b.alpha_composite(im); ims.append(b.convert('RGB'))
s=Image.new('RGB',(sum(i.width for i in ims),H)); x=0
for i in ims: s.paste(i,(x,0)); x+=i.width
s.save(f'{HERE}/out/view.jpg',quality=92)

"""python setp.py key=value ... : change numbers in the table at the top of keeper.py"""
import re,sys
p=str(__import__('pathlib').Path(__file__).resolve().parent/'keeper.py'); s=open(p,encoding='utf8').read()
for a in sys.argv[1:]:
    k,x=a.split('=',1); s,c=re.subn(rf'("{k}": )(?:\([^\n]*?\)|"[^"\n]*"|[^,\n]+)(,)',lambda m:m[1]+x+m[2],s,count=1); assert c,k
open(p,'w',encoding='utf8',newline='\n').write(s)

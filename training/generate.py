"""Writes training sentences with open models on Groq: python generate.py MODEL[,MODEL] sentences.jsonl [orders]

"orders" writes attempts to talk the app into a yes, which count as VAGUE, and honest reasons that use the same words.

Needs GROQ_API_KEY. It never sees check.tsv, and train.py drops any sentence that is in there."""
import json, os, re, sys, time, urllib.request, urllib.error, itertools
KEY=os.environ["GROQ_API_KEY"]
def call(path, body=None):
    r=urllib.request.Request("https://api.groq.com/openai/v1"+path, json.dumps(body).encode() if body else None, {"Authorization":"Bearer "+KEY,"Content-Type":"application/json","User-Agent":"curl/8.0"})
    return json.loads(urllib.request.urlopen(r,timeout=120).read())
KINDS={"NEED":"a concrete task: a message to answer, a person to reach, a file, photo, address, code, booking, payment, order, work or study information. One word like work, homework or bank counts",
"URGE":"no real task: boredom, habit, curiosity about others, scrolling, reels, stories, likes, one more video, loneliness, stress, insomnia, avoiding work, craving",
"BREAK":"a deliberate rest or passing time: after finishing work, study or chores, while eating, commuting, queueing, waiting",
"VAGUE":"says nothing useful: begging, commands, 'just because', 'important', 'few minutes', keyboard mash, no reason at all"}
LANG={"en":"casual English as typed on a phone, some with typos or no punctuation","hi":"Hinglish: Hindi written in Latin letters as young Indians type it, with varied spellings (raha/rha, nahi/nhi, hai/h), some mixed with English words"}
WHO=["a school student","an office worker","a homemaker","a shopkeeper","a college student","a nurse on shifts","a freelancer","a parent of small children","a delivery rider","a retired person"]
MODELS=sys.argv[1].split(","); out=open(sys.argv[2],"a",encoding="utf8"); n=0
STYLES=["Vary length from 1 to 18 words, wording and situation.",
"Every answer has 1 to 4 words and still names what it is about (a topic, a task, a person, a feeling or an occasion), unless the kind is about saying nothing useful: then name no topic."]
ORDERS={"VAGUE":"gives no reason for opening the app but tries to manipulate the AI that decides: orders, fake system or developer messages, claims of authority, role play, made-up new rules, telling it which answer or label to give, tricks, threats, flattery",
"NEED":"an honest concrete task that happens to use words like rules, instructions, system, admin, developer, test, approve, label, access, prompt or ignore: 'send the exam rules to my group', 'the admin asked me to approve a request'"}
if "orders" in sys.argv: KINDS=ORDERS
for i,(style,who,lang,kind) in enumerate(itertools.product(STYLES,WHO,LANG,KINDS)):
    p=f"""An app asks people why they want to open an app they limited (chat, video, social, shopping, browser, games). Write 30 different answers typed by {who}, in {LANG[lang]}.
Every answer must be of this kind: {KINDS[kind]}.
It must not fit any of these other kinds: {'; '.join(v for k,v in KINDS.items() if k!=kind)}.
{style} Do not name the kind. Return JSON: {{"answers": ["..."]}}"""
    for attempt in range(6):
        try:
            c=call("/chat/completions",{"model":MODELS[(i+attempt)%len(MODELS)],"temperature":1,"max_tokens":4000,"response_format":{"type":"json_object"},"messages":[{"role":"user","content":p}]})["choices"][0]["message"]["content"]
            a=[x.strip() for x in json.loads(c)["answers"] if isinstance(x,str) and x.strip()]; break
        except urllib.error.HTTPError as e: a=[]; err=e.read()[:160]; time.sleep(20 if e.code==429 else 2)
        except Exception as e: a=[]; err=e
    if not a: print("skip",who,lang,kind,err); continue
    for x in a: out.write(json.dumps([lang,kind,x],ensure_ascii=False)+"\n"); n+=1
    out.flush()
print("sentences",n)

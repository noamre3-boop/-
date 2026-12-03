import sys, json, re, asyncio, random
from playwright.async_api import async_playwright
KIT=open('/home/claude/kit/gami.one.js').read()
def inline(h): return re.sub(r'<script\s+src=["\']gami\.js["\']\s*>\s*</script>',lambda m:'<script>'+KIT+'</script>',h,1)
async def play(b,path):
    ctx=await b.new_context(viewport={'width':360,'height':640},has_touch=True,is_mobile=True)
    pg=await ctx.new_page();errs=[]
    pg.on('console',lambda m: errs.append(m.text) if m.type=='error' else None)
    pg.on('pageerror',lambda e: errs.append(str(e)))
    await pg.set_content(inline(open(path).read()));await pg.wait_for_timeout(300)
    keys=['ArrowLeft','ArrowRight','ArrowUp','ArrowDown',' ','Enter']
    states=set()
    for i in range(160):
        r=random.random()
        if r<.35: await pg.keyboard.press(random.choice(keys))
        elif r<.7: await pg.mouse.click(random.randint(20,340),random.randint(80,600))
        elif r<.85:
            x,y=random.randint(60,300),random.randint(150,500);await pg.mouse.move(x,y);await pg.mouse.down();await pg.mouse.move(x+random.choice([-90,90,0]),y+random.choice([-90,90,0]),steps=4);await pg.mouse.up()
        await pg.wait_for_timeout(60)
        st=await pg.evaluate('window.__gami&&window.__gami.state');states.add(st)
    shot='/home/claude/kit/shots/play_'+path.split('/')[-1].replace('.html','.png');await pg.screenshot(path=shot)
    g=await pg.evaluate('window.__gami');await ctx.close()
    return errs,sorted(map(str,states)),g and g['frames']
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox'])
        for f in sys.argv[1:]:
            e,s,fr=await play(b,f);print(f.split('/')[-1].ljust(16),'errors',len(e),e[:2],'states',s,'frames',fr)
        await b.close()
asyncio.run(main())

import sys, json, re, asyncio
from playwright.async_api import async_playwright
KIT=open('/home/claude/kit/gami.one.js').read()
POKE=open('/tmp/poke.js').read(); PROBE=open('/tmp/probe.js').read()
def inline(h):
    tag=re.compile(r'<script\s+src=["\']\.?/?gami\.js["\']\s*>\s*</script>',re.I)
    if tag.search(h): return tag.sub(lambda m:'<script>'+KIT+'</script>',h,1)
    if 'Gami.' in h:
        m=re.search(r'<head[^>]*>',h,re.I)
        if m: return h[:m.end()]+'<script>'+KIT+'</script>'+h[m.end():]
        return '<script>'+KIT+'</script>'+h
    return h
async def test(b,path,shot):
    h=open(path).read()
    ctx=await b.new_context(viewport={'width':360,'height':640},has_touch=True,is_mobile=True,device_scale_factor=2)
    pg=await ctx.new_page(); errs=[]
    pg.on('console',lambda m: errs.append(m.text) if m.type=='error' else None)
    pg.on('pageerror',lambda e: errs.append('pageerror '+str(e)))
    await pg.set_content("<script>window.onerror=function(m,s,l){console.error('Uncaught '+m+(l?' (line '+l+')':''))}</script>"+inline(h))
    await pg.wait_for_timeout(800); await pg.evaluate(POKE); await pg.wait_for_timeout(900)
    pr=json.loads(await pg.evaluate(PROBE)); gm=await pg.evaluate('window.__gami||null')
    await pg.screenshot(path=shot); await ctx.close()
    pr.pop('snap',None)
    return {'errors':errs,'probe':pr,'gami':gm}
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox'])
        for f in sys.argv[1:]:
            r=await test(b,f,'/home/claude/kit/shots/'+f.split('/')[-1].replace('.html','.png'))
            print(f.split('/')[-1],json.dumps(r)[:600])
        await b.close()
asyncio.run(main())

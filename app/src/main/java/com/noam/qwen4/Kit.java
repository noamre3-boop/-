package com.noam.qwen4;

import java.util.regex.*;

/** What the model is told about the toolbox for games (assets/play.js), and the page around its code. There is no game here: the rules, the things and the idea are the model's own. */
public final class Kit {
    private static final String SHAPE = "You write games for a phone held upright. A toolbox named G is loaded. G already runs the loop, draws the place, the figures and the textures, reads the fingers, shows the points, the hearts and the opening, winning and losing screens, and plays music. You write only the game itself, in this shape:\n"
        + "```js\nconst GAME = { title:'...', how:'one sentence: how to play', scene:'forest', control:'side', buttons:{}, health:3 };\nlet hero;\nfunction start() { /* make the things of the game. It runs again for every new game, so set every variable here */ }\nfunction update(dt) { /* what has to be watched all the time */ }\n```\n";
    private static final String TOOLS = "TOOLS: G.every(sec, f) again and again (sec may be a function, for example ()=>1.5/G.hard), G.after(sec, f), G.rnd(a,b), G.int(a,b), G.pick(list), G.chance(0.3), G.clamp(v,a,b), G.dist(a,b), G.all('kind'), G.count('kind'), G.nearest(thing,'kind'), G.remove(thing). G.time is the seconds since the start. G.hard grows by itself from 1 to 3 while playing: use it for speeds and amounts.\n"
        + "RULES: G.points(n), G.hurt(n) takes hearts and rests a second by itself, G.heal(n), G.nextLevel(), G.win(), G.lose(). G.score, G.health and G.level can be read. G.hud('Keys', n) shows one more number.\n"
        + "FEEL: G.burst(thing,'#color'), G.pop('+5', thing), G.shake(8), G.flash('#fff'), G.say('text'), G.sound(name): jump shoot hit coin power boom pop swing splash click level.\n";
    private static final String END = "WRITE WELL: Invent. Give the game an idea of its own, a surprise, and at least three kinds of things that behave differently. Something new appears as it goes on, so that no minute is like the one before. Every kind that is made is also used in a rule. Every variable is declared once. Do not write what G does already: no loop, no canvas, no screens, no hearts, no touch code, no G.boot. Use only the names of G that are written here. Keep it between 60 and 170 lines.";
    static final String TEXTURES = "grass moss dirt sand gravel stone rock cobble brick planks wood bark leaves hay metal rust plates concrete asphalt road tiles checker marble water ice snow lava fabric leather fur scales gold crystal glass neon circuit roof windows clouds stars candy dots hazard bone coral";
    /** Two dimensions. */
    static final String FLAT = SHAPE
        + "FIELD: G.W is 400 and G.H about 860, (0,0) is the top left, y grows down. x,y is the middle of a thing. The top 90 hold the numbers and the bottom 140 the thumbs: nothing important stays there.\n"
        + "GAME: scene is one of forest meadow desert snow city night space ocean underwater cave lava candy sky castle neon room board. floor:'grass' covers the field with a texture instead, for games seen from above. control is one of: side (runs left and right and jumps, with gravity), free (moves in all directions), drag (follows the finger), run (stands at its x, a tap jumps, the world comes to it), flap (each tap gives a push up), swipe, tap, none. buttons:{fire:'🔥'} adds round buttons; ask with G.pressed('fire') or G.held('fire'). target:50 wins at 50 points, time:60 is a clock.\n"
        + "HERO: hero = G.hero({look:'ninja', x:200, y:600, w:54, h:58, speed:240}). It is moved by the control. For side, run and flap also jump:660, gravity:1500, jumps:2.\n"
        + "THINGS: const e = G.add('enemy', {look:'slime', x, y, w:44, h:40, vx:0, vy:60, health:2, update(e,dt){ ... }}) . More that can be given: size, color:'#hex', angle, spin, gravity:1500, bounce:true (turns back at the edges), solid:true (nobody goes through), keep:true (is not removed when it is far away), life:3 (gone after 3 seconds), float:true, layer, scale, alpha, text:'5', onTap(e){ }. Any value of your own can be added.\n"
        + "LOOKS: person ninja knight wizard robot zombie skeleton ghost slime monster alien dragon cat dog fox rabbit bird bat fish shark bee spider snake car truck tank ship rocket plane ufo boat tree pine palm bush rock flower mushroom cactus cloud house building tower door crate barrel chest bomb key potion shield sword bolt coin gem crystal heart star apple banana cake egg planet sun spike saw portal bullet fire basket paddle flag box circle ring tri diamond hex wall platform pipe. Or a look of your own from parts: look:[{shape:'circle',x:0,y:0,w:40,h:40,color:'#f80'},{shape:'box',tex:'metal',x:0,y:18,w:30,h:10}].\n"
        + "TEXTURES, for tex: " + TEXTURES + ".\n"
        + "PLACE: G.ground() makes ground at the bottom (for side and run). G.platform(x,y,w). G.wall(x,y,w,h,'brick'). G.world(2400, G.H) makes the world wider, and the view follows the hero. G.scroll.x = 180 makes the world come from the right, G.scroll.y = 120 from above.\n"
        + "MEETING: G.when('hero','coin', (h,c)=>{ G.points(1); G.remove(c); }) runs once each time the two touch. Write these in start.\n"
        + "MOVING: G.chase(e, hero, speed), G.flee(e, hero, speed), G.wander(e, speed), G.patrol(e, x1, x2, speed), G.slide(e, x, y, sec) glides there, G.shoot({from:hero, look:'bullet', dir:'up', speed:520}) makes a 'bullet' (or at:thing, angle:0.5, kind:'laser'), G.jump(e).\n"
        + "FINGERS: G.onTap((x,y,thing)=>{ }), G.onSwipe(dir=>{ }) with dir up down left right, G.onDrag((x,y,phase)=>{ }) with phase down move up. Write these in start.\n"
        + "BOARD, for games on squares: const b = G.grid({cols:9, rows:14}) draws the board. b.size, b.x(col), b.y(row) give the middle of a square, b.col(x), b.row(y), b.in(col,row), b.get(col,row), b.set(col,row,v), b.free() gives an empty [col,row], b.onTap((col,row)=>{ }). Cells may hold things: b.put(e,col,row,0.12) moves a thing there and remembers it in e.col, e.row; b.drop(e) removes it from the board and from the game; b.swap(e1,e2); b.step(col,row,'up',wrap) is the next [col,row] in a direction; b.near(col,row) the neighbours; b.lines(3) all things that stand three in a row with the same e.type; b.group(e) all that touch it with the same type; b.fall(0.2) lets things fall and returns the empty [col,row] places. Step the game with G.every.\n"
        + TOOLS + "DRAWING, only when it is needed: function draw(c) gets the canvas context; G.shape('star',x,y,w,h,{color}), G.fill('brick',x,y,w,h), G.text('hi',x,y,24,'#fff').\n" + END;
    /** Three dimensions. */
    static final String DEEP = SHAPE.replace("scene:'forest', control:'side'", "scene:'forest', view:'behind', control:'walk'")
        + "WORLD: 1 is a metre. The ground is flat at y=0, x goes to the side, z is forward, y is up. x,z is the middle of a thing and y is its foot. A person is 1.8 high. The hero starts at 0,0 and looks to +z.\n"
        + "GAME: scene is one of forest meadow desert snow city night space ocean cave lava candy sky castle neon. view is one of behind eyes top side. control is one of: walk (joystick, and dragging looks around), drive (a car with steering), fly (a plane or a space ship), run (runs forward by itself in three lanes, swipes change lanes and jump). buttons:{fire:'🔥'} adds round buttons; ask with G.pressed('fire') or G.held('fire'). hills:4 makes hills. target:50 wins at 50 points, time:90 is a clock.\n"
        + "HERO: hero = G.hero({look:'robot', holds:'gun', speed:7, jump:8.4}). holds is gun sword axe or staff. For drive speed is about 28, for fly 22, for run 11. Where it looks: hero.turn, an angle.\n"
        + "THINGS: const e = G.add('zombie', {look:'zombie', x, z, health:2, maxHealth:2, speed:2.5, update(e,dt){ ... }}). More that can be given: y, size (its height), w, h, d, color:'#hex', turn, vx, vy, vz, gravity:true, solid:true (nobody goes through), keep:true (is not removed when it is far away), life:3, float:true, spin:2. Any value of your own can be added.\n"
        + "LOOKS: person robot zombie knight ninja wizard skeleton alien monster dragon ghost slime spider cat rabbit bird fish car truck tank ship plane ufo boat tree pine palm bush rock cactus crystal mushroom flower house building tower wall crate barrel chest lamp fence pillar snowman coin gem heart star key potion bomb portal spike fire ramp flag box ball tube cone ring. Or a look of your own from parts: look:[{shape:'box',tex:'metal',x:0,y:0.5,z:0,w:1,h:1,d:2},{shape:'ball',color:'#f80',y:1.4,size:0.6}] with shape box ball tube cone ring gem roof wedge.\n"
        + "TEXTURES, for tex: " + TEXTURES + ".\n"
        + "PLACE: G.decorate(90) fills the world with what belongs to the scene. G.scatter('pine', 60, {area:100, min:9}) puts many of one look. G.box(x, y, z, w, h, d, 'brick') is a solid block: walls, floors, stairs, towers. G.ground({tex:'sand', hills:3}) only for another ground.\n"
        + "RACE: const t = G.track({bends:9, width:14}) makes a closed road; const p = t.at(0); G.hero({look:'car', x:p.x, z:p.z, turn:p.turn, speed:28}); G.racer({speed:22}) adds a rival. Laps, places and winning are done by G. t.at(0.3, 2) is a place on the road, at 30 percent of it and 2 metres to the side.\n"
        + "RUNNING IN LANES: with control run the lanes are x -2.6, 0 and 2.6. Make things ahead at z: hero.z + 60 with G.every; the ground goes on for ever.\n"
        + "MEETING: G.when('hero','coin', (h,c)=>{ G.points(1); G.remove(c); }) runs once each time the two touch. Write these in start.\n"
        + "MOVING: G.chase(e, hero, speed), G.flee(e, hero, speed), G.wander(e, speed). G.shoot({speed:45}) shoots from the hero to where it looks and helps to aim; it makes a 'bullet'. G.shoot({from:e, at:hero, kind:'shot', speed:14, color:'#f00'}) for a rival. G.jump(e).\n"
        + TOOLS + END;

    /** Everything the model needs to know for this kind of game: the words, and one whole game that shows how they work together. */
    static String teach(boolean three, String control) { return (three ? DEEP : FLAT) + "\nHERE IS A WHOLE GAME, as an example of how the parts work together:\n```js\n" + Shown.of(three, control).trim() + "\n```\nYour game is another one: its own idea, things, rules and names. Use the same way of writing."; }
    private static final java.util.Set<String> NAMES = new java.util.HashSet<>(java.util.Arrays.asList(("W H me score health level time hard pad cam scroll things playing over board line scene camera renderer dirs three textures looks slow won game clamp lerp rnd random int pick chance shuffle dist noise mix dark light tex sound hud say flash points addScore hurt heal shake nextLevel win lose gameOver every after when hit collide tween slide all count each first remove clear nearest onTap onSwipe onDrag onPress held pressed add make hero ground platform wall world follow jump angle chase flee wander patrol shoot grid burst pop trail shape fill text touch report boot mat heightAt scatter scatterSolids decorate box track racer aim").split(" ")));
    /** A slip in a name of the toolbox is put right here; nobody has to think about it. */
    static String names(String code) {
        Matcher m = Pattern.compile("\\bG\\.([A-Za-z]\\w*)").matcher(code); StringBuffer b = new StringBuffer();
        while (m.find()) { String n = m.group(1), k = n; if (!NAMES.contains(n)) { int best = 3; for (String x : NAMES) { int d = far(n.toLowerCase(), x.toLowerCase()); if (d < best && d <= Math.max(1, x.length() / 4)) { best = d; k = x; } } } m.appendReplacement(b, Matcher.quoteReplacement("G." + k)); }
        return m.appendTail(b).toString();
    }
    private static int far(String a, String b) { int[] m = new int[b.length() + 1]; for (int j = 0; j < m.length; j++) m[j] = j; for (int i = 1; i <= a.length(); i++) { int p = m[0]; m[0] = i; for (int j = 1; j <= b.length(); j++) { int t = m[j]; m[j] = Math.min(Math.min(m[j] + 1, m[j - 1] + 1), p + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); p = t; } } return m[b.length()]; }
    static final String BOOT = "<script>G.boot(typeof GAME=='undefined'?{}:GAME,typeof start=='function'?start:null,typeof update=='function'?update:null,typeof draw=='function'?draw:null)</script>";
    /** The page around the code. */
    static String page(String title, String code, boolean three, boolean he) {
        return "<!doctype html>\n<html lang=\"" + (he ? "he\" dir=\"rtl" : "en") + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover\"><title>" + title.replaceAll("[<>&]", "") + "</title>\n"
            + (three ? "<script src=\"three.js\"></script>" : "") + "<script src=\"play.js\"></script></head><body>\n<script>\n" + code.trim() + "\n</script>\n" + BOOT + "\n</body></html>\n";
    }
    /** Is this a page that was made with the toolbox? */
    static boolean made(String page) { return page.contains("src=\"play.js\"") && page.contains("G.boot("); }
    private static final Pattern IN = Pattern.compile("<body>\\s*<script>\\n([\\s\\S]*?)\\n</script>\\s*<script>G\\.boot\\(");
    static String code(String page) { Matcher m = IN.matcher(page); return m.find() ? m.group(1) : page; }
    static String with(String page, String code) { Matcher m = IN.matcher(page); return m.find() ? page.substring(0, m.start(1)) + code.trim() + page.substring(m.end(1)) : page; }
    /** The number of lines above the code, so that a mistake can be shown where it is. */
    static int above(String page) { Matcher m = IN.matcher(page); if (!m.find()) return 0; int n = 0; for (int i = 0; i < m.start(1); i++) if (page.charAt(i) == '\n') n++; return n; }
    /** The code out of an answer: the longest block, without what belongs to the page. */
    static String clean(String t) {
        Matcher m = Pattern.compile("```[a-zA-Z]*\\s*\\n([\\s\\S]*?)(?:\\n```|$)").matcher(t); String b = ""; while (m.find()) if (m.group(1).length() > b.length()) b = m.group(1); if (b.isEmpty()) b = t;
        if (b.contains("<script")) { Matcher s = Pattern.compile("<script[^>]*>([\\s\\S]*?)</script>").matcher(b); String k = ""; while (s.find()) if (s.group(1).length() > k.length()) k = s.group(1); if (!k.isEmpty()) b = k; }
        b = b.replaceAll("(?m)^\\s*(window\\.)?G\\.boot\\(.*\\);?\\s*$", "").replaceAll("(?m)^\\s*(export|import)\\s.*$", "").replaceAll("(?m)^(var|let|const) G\\s*=.*$", "");
        return names(Specs.straight(b.trim()));
    }
}

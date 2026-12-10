// Alg sets and Academy lessons
import {OLL, PLL} from './core.js';
import {F2L} from './f2l.js';

const OLL_NAMES = {21:'H',22:'Pi',23:'Headlights',24:'Chameleon',25:'Bowtie',26:'Antisune',27:'Sune',33:'T',37:'Fish',43:'P',44:'P',45:'T-Edge',57:'H-Edge'};

export const SETS = {
  oll2: { title: 'OLL בשני שלבים', sub: '10 אלגוריתמים · מתחילים', kind: 'oll', cases: [
    {id:'e-dot', name:'נקודה', en:'Dot', alg:"F R U R' U' F' U2 F U R U' R' F'", step:'קצוות'},
    {id:'e-l', name:'צורת L', en:'L-shape', alg:"F U R U' R' F'", step:'קצוות'},
    {id:'e-line', name:'קו', en:'Line', alg:"F R U R' U' F'", step:'קצוות'},
    {id:'c-sune', name:'סון', en:'Sune', alg:"R U R' U R U2 R'", step:'פינות'},
    {id:'c-anti', name:'אנטי-סון', en:'Antisune', alg:"R U2 R' U' R U' R'", step:'פינות'},
    {id:'c-h', name:'H', en:'H', alg:"R U R' U R U' R' U R U2 R'", step:'פינות'},
    {id:'c-pi', name:'פאי', en:'Pi', alg:"R U2 R2 U' R2 U' R2 U2 R", step:'פינות'},
    {id:'c-u', name:'פנסים', en:'Headlights', alg:"R2 D' R U2 R' D R U2 R", step:'פינות'},
    {id:'c-t', name:'T', en:'T', alg:"r U R' U' r' F R F'", step:'פינות'},
    {id:'c-l', name:'פפיון', en:'Bowtie', alg:"F' r U R' U' r' F R", step:'פינות'},
  ]},
  pll2: { title: 'PLL בשני שלבים', sub: '6 אלגוריתמים · מתחילים', kind: 'pll', cases: [
    {id:'p-t', name:'T-Perm', en:'פנסים בצד', alg:"R U R' U' R' F R2 U' R' U' R U R' F'", step:'פינות'},
    {id:'p-y', name:'Y-Perm', en:'אלכסון', alg:"F R U' R' U' R U R' F' R U R' U' R' F R F'", step:'פינות'},
    {id:'p-ua', name:'Ua-Perm', en:'3 קצוות', alg:"R U' R U R U R U' R' U' R2", step:'קצוות'},
    {id:'p-ub', name:'Ub-Perm', en:'3 קצוות', alg:"R2 U R U R' U' R' U' R' U R'", step:'קצוות'},
    {id:'p-h', name:'H-Perm', en:'הצלבה', alg:"R2 U2 R U2 R2 U2 R2 U2 R U2 R2", step:'קצוות'},
    {id:'p-z', name:'Z-Perm', en:'שכנים', alg:"R' U' R U' R U R U' R' U R U R2 U' R'", step:'קצוות'},
  ]},
  f2l: { title: 'F2L', sub: '41 מקרים · הזוג הימני-קדמי', kind: 'f2l', cases: F2L },
  pll: { title: 'PLL מלא', sub: '21 אלגוריתמים · מתקדם', kind: 'pll', cases: PLL.map(([n, a]) => ({id: 'pll-' + n, name: n + '-Perm', en: '', alg: a})) },
  oll: { title: 'OLL מלא', sub: '57 אלגוריתמים · מתקדם', kind: 'oll', cases: OLL.map((a, i) => ({id: 'oll-' + (i + 1), name: 'OLL ' + (i + 1), en: OLL_NAMES[i + 1] || '', alg: a})) },
};
export const SET_ORDER = ['f2l', 'oll2', 'pll2', 'oll', 'pll'];
export const SET_SHORT = {f2l: 'F2L', oll2: 'OLL קל', pll2: 'PLL קל', oll: 'OLL מלא', pll: 'PLL מלא'};

// Lesson blocks: p = paragraph, moves = tappable single moves, demo = animated alg (setup = inverse of alg), tip, go = button to a screen
export const LESSONS = [
  { id:'intro', title:'הכרת הקובייה', mins:2, blocks:[
    {t:'p', x:'לקובייה יש 3 סוגי חלקים. המרכזים (6) לא זזים אף פעם – הם קובעים את הצבע של כל פאה. הקצוות (12) הם חלקים עם 2 צבעים, והפינות (8) עם 3 צבעים.'},
    {t:'hl', label:'הראה מרכזים', set:'centers'}, {t:'hl', label:'הראה קצוות', set:'edges'}, {t:'hl', label:'הראה פינות', set:'corners'},
    {t:'p', x:'צבעים נגדיים תמיד מול זה: לבן מול צהוב, ירוק מול כחול, אדום מול כתום. באפליקציה מחזיקים צהוב למעלה וירוק מקדימה, והצלב הלבן נבנה למטה.'},
    {t:'tip', x:'אף פעם לא "פותרים פאה". פותרים חלקים למקום הנכון ביחס למרכזים.'},
  ]},
  { id:'notation', title:'סימון מהלכים', mins:3, blocks:[
    {t:'p', x:'כל אות היא פאה: R ימין, L שמאל, U למעלה, D למטה, F קדימה, B אחורה. אות לבד = סיבוב של רבע עם כיוון השעון, כשמסתכלים ישר על הפאה הזו.'},
    {t:'moves', list:['R','L','U','D','F','B']},
    {t:'p', x:'גרש (\') = נגד כיוון השעון. 2 = חצי סיבוב. לחץ על כל מהלך כדי לראות אותו.'},
    {t:'moves', list:["R'","U'","F'",'R2','U2','F2']},
    {t:'demo', label:'נסה רצף: R U R\' U\'', alg:"R U R' U'", plain:true},
    {t:'tip', x:'הרצף R U R\' U\' נקרא "סקסי מוב". 6 פעמים ברצף מחזירים את הקובייה לאיך שהתחילה.'},
  ]},
  { id:'cross', title:'הצלב', mins:5, blocks:[
    {t:'p', x:'השלב הראשון: ארבעת הקצוות הלבנים בשכבה התחתונה, וכל קצה מתאים גם למרכז שלידו. ככה נראה צלב גמור:'},
    {t:'hl', label:'הראה את חלקי הצלב', set:'cross'},
    {t:'p', x:'בונים את הצלב ישר למטה, בלי לבנות למעלה ולהפוך. כל צלב אפשרי ב-8 מהלכים או פחות, ובממוצע בערך 6.'},
    {t:'p', x:'שלושה מצבים שחוזרים כל הזמן. בכל הדגמה הקובייה מתחילה עם הקצה הירוק-לבן במקום אחר, ורואים איך מכניסים אותו:'},
    {t:'demo', label:'הקצה למעלה, הלבן למעלה: F2', alg:'F2'},
    {t:'demo', label:'הקצה בשכבה האמצעית: F', alg:'F'},
    {t:'demo', label:'הקצה למעלה והפוך: U\' R\' F R', alg:"U' R' F R"},
    {t:'tip', x:'תכנן את כל הצלב לפני הסיבוב הראשון. במאמן הצלב תראה אחרי כל סיבוב כמה מהלכים נשארו: ירוק אם התקרבת, אדום אם התרחקת.'},
    {t:'go', label:'למאמן הצלב', to:'cross'},
  ]},
  { id:'f2l', title:'F2L – זוגות', mins:6, blocks:[
    {t:'p', x:'שתי השכבות הראשונות (F2L): בכל פעם מחברים פינה לבנה לקצה המתאים לה, ומכניסים את הזוג לחריץ שלו. יש 4 חריצים, אז 4 זוגות.'},
    {t:'p', x:'המקרה הבסיסי: הזוג כבר מחובר למעלה, ומכניסים אותו ב-3 מהלכים.'},
    {t:'demo', label:'הכנסה ימינה: R U R\'', alg:"R U R'"},
    {t:'demo', label:'הכנסה שמאלה: F\' U\' F', alg:"F' U' F"},
    {t:'p', x:'כשהפינה והקצה למעלה אבל לא מחוברים, קודם מזיזים עם U ורק אז מכניסים:'},
    {t:'demo', label:'חיבור והכנסה: U R U\' R\'', alg:"U R U' R'"},
    {t:'demo', label:'פירוק וחיבור: U\' R U R\' U2 R U\' R\'', alg:"U' R U R' U2 R U' R'"},
    {t:'tip', x:'שלושה רעיונות פותרים כמעט הכול: להפריד את הפינה מהקצה, לחבר אותם לזוג, ולהכניס. במאמן F2L יש את כל 41 המקרים עם הדגמה חיה.'},
    {t:'go', label:'למד את 41 המקרים', to:'trainer:f2l'},
    {t:'go', label:'תרגל F2L על ערבוב אמיתי', to:'guided'},
  ]},
  { id:'live', title:'איך לומדים אלגוריתם', mins:2, blocks:[
    {t:'p', x:'במאמן האלגוריתמים יש מצב "למד חי". מתחילים מקובייה פתורה, והאפליקציה מראה צעד אחרי צעד איך להגיע למקרה, ואז איך לפתור אותו בחזרה.'},
    {t:'p', x:'כל מקרה עובר 3 סבבים: מודרך (חצים על הקובייה), רמזים (רואים רק את הרשימה), ומהזיכרון (בלי כלום, עם זמן). אחרי סבב מהזיכרון בלי טעויות המקרה מסומן כ"יודע".'},
    {t:'tip', x:'5 מקרים חדשים ביום זה קצב מצוין. עדיף לחזור כל יום על מה שכבר למדת מאשר ללמוד 20 בבת אחת.'},
    {t:'go', label:'התחל עם OLL קל', to:'trainer:oll2'},
  ]},
  { id:'oll2', title:'OLL בשני שלבים', mins:5, blocks:[
    {t:'p', x:'OLL = כיוון השכבה העליונה – שכל הצהוב יהיה למעלה. בשיטת שני שלבים: קודם מסדרים צלב צהוב (3 אלגוריתמים), ואז את הפינות (7 אלגוריתמים).'},
    {t:'demo', label:'צלב צהוב מקו: F R U R\' U\' F\'', alg:"F R U R' U' F'"},
    {t:'demo', label:'צלב צהוב מ-L: F U R U\' R\' F\'', alg:"F U R U' R' F'"},
    {t:'demo', label:'פינות – Sune', alg:"R U R' U R U2 R'"},
    {t:'demo', label:'פינות – Antisune', alg:"R U2 R' U' R U' R'"},
    {t:'tip', x:'Sune ו-Antisune הכי נפוצים. תתחיל מהם.'},
    {t:'go', label:'פתח מאמן OLL בשני שלבים', to:'trainer:oll2'},
  ]},
  { id:'pll2', title:'PLL בשני שלבים', mins:5, blocks:[
    {t:'p', x:'PLL = סידור החלקים בשכבה העליונה. קודם מסדרים את הפינות: אם יש "פנסים" (שתי פינות באותו צבע בצד אחד) – T-Perm. אם אין – Y-Perm.'},
    {t:'demo', label:'T-Perm', alg:"R U R' U' R' F R2 U' R' U' R U R' F'"},
    {t:'p', x:'אחר כך הקצוות: Ua/Ub מסובבים 3 קצוות, H ו-Z מחליפים זוגות.'},
    {t:'demo', label:'Ua-Perm', alg:"R U' R U R U R U' R' U' R2"},
    {t:'go', label:'פתח מאמן PLL בשני שלבים', to:'trainer:pll2'},
  ]},
  { id:'speed', title:'להיות מהיר', mins:3, blocks:[
    {t:'p', x:'רוב הזמן הולך על עצירות, לא על סיבובים איטיים. שלושה דברים מורידים זמנים הכי מהר:'},
    {t:'p', x:'1. אלגוריתמים בלי לחשוב – תרגל במאמן עד שהזמן לכל אחד מתחת ל-2 שניות.  2. Look-ahead – לסובב לאט יותר אבל בלי לעצור.  3. פחות מהלכים – השווה את הפתרון שלך לפתרון המיטבי באימון המודרך.'},
    {t:'tip', x:'בטיימר עם הקובייה החכמה תקבל ניתוח של כל פתרון: כמה זמן ומהלכים לקח כל שלב, ומה היה אפשר לחסוך.'},
    {t:'go', label:'לטיימר', to:'timer'},
  ]},
];

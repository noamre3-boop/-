// Alg sets and Academy lessons
import {OLL, PLL} from './core.js';

const OLL_NAMES = {21:'H',22:'Pi',23:'Headlights',24:'Chameleon',25:'Bowtie',26:'Antisune',27:'Sune',33:'T',37:'Fish',43:'P',44:'P',45:'T-Edge',57:'H-Edge'};

export const SETS = {
  oll2: { title: 'OLL בשני שלבים', sub: '10 אלגוריתמים · מתחילים', kind: 'oll', cases: [
    {id:'e-dot', name:'נקודה', en:'Dot', alg:"F R U R' U' F' f R U R' U' f'", step:'קצוות'},
    {id:'e-l', name:'צורת L', en:'L-shape', alg:"f R U R' U' f'", step:'קצוות'},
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
    {id:'p-ua', name:'Ua-Perm', en:'3 קצוות', alg:"M2 U M U2 M' U M2", step:'קצוות'},
    {id:'p-ub', name:'Ub-Perm', en:'3 קצוות', alg:"M2 U' M U2 M' U' M2", step:'קצוות'},
    {id:'p-h', name:'H-Perm', en:'הצלבה', alg:"M2 U M2 U2 M2 U M2", step:'קצוות'},
    {id:'p-z', name:'Z-Perm', en:'שכנים', alg:"M' U M2 U M2 U M' U2 M2", step:'קצוות'},
  ]},
  pll: { title: 'PLL מלא', sub: '21 אלגוריתמים · מתקדם', kind: 'pll', cases: PLL.map(([n, a]) => ({id: 'pll-' + n, name: n + '-Perm', en: '', alg: a})) },
  oll: { title: 'OLL מלא', sub: '57 אלגוריתמים · מתקדם', kind: 'oll', cases: OLL.map((a, i) => ({id: 'oll-' + (i + 1), name: 'OLL ' + (i + 1), en: OLL_NAMES[i + 1] || '', alg: a})) },
};
export const SET_ORDER = ['oll2', 'pll2', 'pll', 'oll'];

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
  { id:'cross', title:'הצלב', mins:4, blocks:[
    {t:'p', x:'השלב הראשון: 4 הקצוות הלבנים למטה, כשכל קצה מתאים גם למרכז שלידו. המטרה – צלב ב-8 מהלכים או פחות.'},
    {t:'hl', label:'הראה את חלקי הצלב', set:'cross'},
    {t:'p', x:'טיפים: תכנן את כל הצלב לפני שאתה מתחיל לסובב. בנה אותו ישר למטה ולא למעלה ואז להפוך. אל תסדר קצה אחד אחרי השני – חפש מהלך שמסדר שניים יחד.'},
    {t:'go', label:'תרגל צלב עכשיו', to:'guided'},
    {t:'tip', x:'באימון המודרך תמיד תראה את הצלב הכי קצר שקיים. אחרי כל ניסיון שלך, השווה כמה מהלכים לקח לך.'},
  ]},
  { id:'f2l', title:'F2L – זוגות', mins:5, blocks:[
    {t:'p', x:'F2L = שתי השכבות הראשונות. בכל פעם מחברים פינה לבנה לקצה המתאים, ומכניסים את הזוג לחריץ שלו. יש 4 חריצים, אז 4 זוגות.'},
    {t:'p', x:'המקרה הבסיסי: הזוג כבר מחובר למעלה – מכניסים אותו בשלושה מהלכים.'},
    {t:'demo', label:'הכנסה: R U R\'', alg:"R U R'"},
    {t:'demo', label:'הכנסה הפוכה: F\' U\' F', alg:"F' U' F"},
    {t:'p', x:'כשהזוג מפורק, קודם מחברים אותו עם U ואז מכניסים:'},
    {t:'demo', label:'חיבור והכנסה: U R U\' R\'', alg:"U R U' R'"},
    {t:'demo', label:'מקרה נפוץ: R U\' R\' U R U R\'', alg:"R U' R' U R U R'"},
    {t:'tip', x:'הסוד של F2L מהיר: בזמן שאתה מכניס זוג, כבר תחפש את הזוג הבא (look-ahead).'},
    {t:'go', label:'תרגל F2L באימון מודרך', to:'guided'},
  ]},
  { id:'oll2', title:'OLL בשני שלבים', mins:5, blocks:[
    {t:'p', x:'OLL = כיוון השכבה העליונה – שכל הצהוב יהיה למעלה. בשיטת שני שלבים: קודם מסדרים צלב צהוב (3 אלגוריתמים), ואז את הפינות (7 אלגוריתמים).'},
    {t:'demo', label:'צלב צהוב מקו: F R U R\' U\' F\'', alg:"F R U R' U' F'"},
    {t:'demo', label:'צלב צהוב מ-L: f R U R\' U\' f\'', alg:"f R U R' U' f'"},
    {t:'demo', label:'פינות – Sune', alg:"R U R' U R U2 R'"},
    {t:'demo', label:'פינות – Antisune', alg:"R U2 R' U' R U' R'"},
    {t:'tip', x:'Sune ו-Antisune הכי נפוצים. תתחיל מהם.'},
    {t:'go', label:'פתח מאמן OLL בשני שלבים', to:'trainer:oll2'},
  ]},
  { id:'pll2', title:'PLL בשני שלבים', mins:5, blocks:[
    {t:'p', x:'PLL = סידור החלקים בשכבה העליונה. קודם מסדרים את הפינות: אם יש "פנסים" (שתי פינות באותו צבע בצד אחד) – T-Perm. אם אין – Y-Perm.'},
    {t:'demo', label:'T-Perm', alg:"R U R' U' R' F R2 U' R' U' R U R' F'"},
    {t:'p', x:'אחר כך הקצוות: Ua/Ub מסובבים 3 קצוות, H ו-Z מחליפים זוגות.'},
    {t:'demo', label:'Ua-Perm', alg:"M2 U M U2 M' U M2"},
    {t:'go', label:'פתח מאמן PLL בשני שלבים', to:'trainer:pll2'},
  ]},
  { id:'speed', title:'להיות מהיר', mins:3, blocks:[
    {t:'p', x:'רוב הזמן הולך על עצירות, לא על סיבובים איטיים. שלושה דברים מורידים זמנים הכי מהר:'},
    {t:'p', x:'1. אלגוריתמים בלי לחשוב – תרגל במאמן עד שהזמן לכל אחד מתחת ל-2 שניות.  2. Look-ahead – לסובב לאט יותר אבל בלי לעצור.  3. פחות מהלכים – השווה את הפתרון שלך לפתרון המיטבי באימון המודרך.'},
    {t:'tip', x:'בטיימר עם הקובייה החכמה תקבל ניתוח של כל פתרון: כמה זמן ומהלכים לקח כל שלב, ומה היה אפשר לחסוך.'},
    {t:'go', label:'לטיימר', to:'timer'},
  ]},
];

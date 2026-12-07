# שרת הסנכרון של Cockpit

שרת קטן וחינמי ב-Cloudflare שמחזיק **עותק מוצפן** של המידע שלך (משימות, כספת, סטטיסטיקות).
ההצפנה נעשית בטלפון עם הסיסמה שלך, אז השרת (וגם מי שמפעיל אותו) לא יכול לקרוא כלום, רק טקסט מוצפן.

- חינם, בלי כרטיס אשראי.
- מוגבל ל-25 חשבונות כדי שזרים לא ימלאו את מסד הנתונים (`MAX_ACCOUNTS` בראש `worker.js`).
- 5 ניסיונות התחברות שגויים נועלים את החשבון ל-15 דקות.
- **שכחת סיסמה = המידע שבענן אבוד.** אין שחזור, וזה בכוונה. המידע שבטלפון נשאר.

## הקמה דרך האתר (בלי להתקין כלום)

1. פתח חשבון חינמי ב-https://dash.cloudflare.com/sign-up
2. **מסד נתונים**: בתפריט **Storage & Databases → D1 SQL database → Create database**, שם: `cockpit`.
   אחרי שנוצר: לשונית **Console**, הדבק את כל התוכן של `schema.sql` ולחץ **Execute**.
3. **ה-Worker**: **Workers & Pages → Create → Create Worker**, שם: `cockpit-sync`, **Deploy**.
   אחר כך **Edit code**, מחק את הקוד שיש, הדבק את כל התוכן של `worker.js` ו-**Deploy**.
4. **חיבור המסד ל-Worker**: ב-Worker שיצרת, **Settings → Bindings → Add → D1 database**.
   *Variable name* חייב להיות בדיוק `DB`, ובמסד בחר `cockpit`. שמור (Deploy).
5. **בדיקה**: פתח בדפדפן את כתובת ה-Worker (משהו כמו `https://cockpit-sync.<השם-שלך>.workers.dev`).
   אם אתה רואה `{"ok":true,"service":"cockpit-sync"}`, השרת עובד.
6. **באפליקציה**: טאב חשבון → הדבק את הכתובת → **שמור ובדוק** → צור חשבון.

> שמות הכפתורים בלוח של Cloudflare משתנים מדי פעם. אם משהו לא נראה כמו כאן, חפש את אותו רעיון: מסד D1, Worker, ו-binding בשם `DB`.

## הקמה משורת הפקודה (אלטרנטיבה)

```bash
npm install -g wrangler
wrangler login
wrangler d1 create cockpit
```

העתק את ה-`database_id` שהודפס לתוך `wrangler.toml` (בתיקייה הזאת), ואז:

```bash
wrangler d1 execute cockpit --remote --file=schema.sql
wrangler deploy
```

## הפרוטוקול בקצרה

- מזהה החשבון ואימות ההתחברות נגזרים בטלפון מהסיסמה עם PBKDF2 (600,000 סבבים) ו-HMAC. הסיסמה עצמה לא נשלחת.
- המידע מוצפן ב-AES-256-GCM עם מפתח אקראי, והמפתח הזה נעול במפתח שנגזר מהסיסמה.
- העדכון בשרת אופטימי: אם שני טלפונים כתבו במקביל, השרת מחזיר 409 והטלפון ממזג ושולח שוב.

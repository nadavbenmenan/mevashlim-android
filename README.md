# מה מבשלים: אפליקציית אנדרואיד

Capacitor. הקוד של האפליקציה ארוז בתוך קובץ ההתקנה (`www`, מוכן על ידי `קוד/אפליקציה אנדרואיד/הכנת האפליקציה.py`).
קוד נייטיב (`android/app/src/main/java/io/github/nadavbenmenan/mevashlim/`):
- `PhonePlugin.java` (`Capacitor.Plugins.Phone`): עותק של הנתונים וגיבוי, התקנת עדכון, ייצוא, הדפסה ל-PDF, מסך דולק.
- `AlarmPlugin.java`, `Alarms.java`, `AlarmReceiver`, `AlarmStopReceiver`, `BootReceiver`: טיימר כשעון מעורר, וקליטת שיתוף מאפליקציה אחרת.
- בנייה: GitHub Actions (`.github/workflows/build.yml`) עם המפתח מהסודות `KEYSTORE_B64` ו-`KEYSTORE_PASSWORD`. המפתח ב-`keys/` (לא בגיט, לא למחוק).

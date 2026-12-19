set -e
M=app/src/main
mkdir -p $M/java/com/ibrahim/focus $M/res/xml $M/res/values $M/res/mipmap-xxxhdpi $M/assets app

# أسماء بديلة (إن غيّر الرفع النقاط إلى شرطات سفلية)
[ -f app.build.gradle.kts ] || { [ -f app_build_gradle.kts ] && mv app_build_gradle.kts app.build.gradle.kts; } || true
[ -f pdf.min.mjs ] || { [ -f pdf_min.mjs ] && mv pdf_min.mjs pdf.min.mjs; } || true
[ -f pdf.worker.min.mjs ] || { [ -f pdf_worker_min.mjs ] && mv pdf_worker_min.mjs pdf.worker.min.mjs; } || true

# فحص الملفات الناقصة برسالة واضحة
miss=0
for f in app.build.gradle.kts AndroidManifest.xml lock_service.xml strings.xml index.html manifest.json sw.js pdf.min.mjs pdf.worker.min.mjs; do
  [ -f "$f" ] || { echo "ERROR: الملف ناقص: $f"; miss=1; }
done
grep -qs "object Lk" *.kt || { echo "ERROR: لا يوجد 'object Lk' (ملف Lk.kt ناقص)"; miss=1; }
grep -qs "class NotifReceiver" *.kt || { echo "ERROR: NotifReceiver.kt ناقص"; miss=1; }
grep -qs "class StopReceiver" *.kt || { echo "ERROR: StopReceiver.kt ناقص"; miss=1; }
[ "$miss" = 0 ] || exit 1

# أيقونات احتياطية إن لم ترفع أيقونتك
if [ ! -f icon.png ]; then convert -size 512x512 xc:'#14214f' -fill '#ff8a00' -draw 'circle 256,256 256,60' -fill white -draw 'circle 256,256 256,130' -fill '#ff8a00' -draw 'circle 256,256 256,190' icon.png; fi
if [ ! -f ic_launcher.png ]; then convert icon.png -resize 192x192 ic_launcher.png; fi

mv app.build.gradle.kts app/build.gradle.kts
mv AndroidManifest.xml $M/
mv *.kt $M/java/com/ibrahim/focus/
mv lock_service.xml $M/res/xml/
mv strings.xml $M/res/values/
mv ic_launcher.png $M/res/mipmap-xxxhdpi/
mv index.html manifest.json sw.js icon.png pdf.min.mjs pdf.worker.min.mjs $M/assets/

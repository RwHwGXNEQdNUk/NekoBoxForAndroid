#!/bin/bash
# Upload the arm64 APK to a few temporary hosts and print every URL that worked.
set -u
APK=$(find app/build/outputs/apk -name '*arm64-v8a*.apk' | head -1)
if [ -z "$APK" ]; then echo "APK_NOT_FOUND"; exit 0; fi
ls -la "$APK"
SIZE=$(stat -c %s "$APK")
echo "APK_SIZE=$SIZE"

echo "== uguu.se"
timeout 300 curl -s -F "files[]=@$APK" https://uguu.se/upload.php || echo "uguu failed"
echo
echo "== tmpfiles.org"
timeout 300 curl -s -F "file=@$APK" https://tmpfiles.org/api/v1/upload || echo "tmpfiles failed"
echo
echo "== 0x0.st"
timeout 300 curl -s -F "file=@$APK" https://0x0.st || echo "0x0 failed"
echo
echo "== litterbox"
timeout 300 curl -s -F "reqtype=fileupload" -F "time=72h" -F "fileToUpload=@$APK" https://litterbox.catbox.moe/resources/internals/api.php || echo "litterbox failed"
echo
echo "== bashupload"
timeout 300 curl -s -T "$APK" https://bashupload.com/ | grep -o 'https://bashupload.com/[^ ]*' || echo "bashupload failed"
echo "== done"

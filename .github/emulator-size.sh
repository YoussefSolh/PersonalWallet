look() {
  apk=$1/app/build/outputs/apk/release/app-release.apk
  bundle=$1/app/build/outputs/bundle/release/app-release.aab
  python3 scripts/app_size.py $apk
  echo "== the profile"; unzip -l $apk | grep -i "dexopt"; unzip -l $bundle | grep -i "profiles/"
  echo "== the largest files, compressed"; unzip -v $apk | awk '$1 ~ /^[0-9]+$/ && NF >= 8 {print $3, $1, $8}' | sort -n -r | head -45
  echo "== all kinds of small files"; unzip -Z1 $apk | grep -v "^res/\|^lib/" | sed -E 's#[^/]*\.([a-z_A-Z]+)$#*.\1#' | sort | uniq -c | sort -rn | head -40
  tool=$(find $ANDROID_HOME/cmdline-tools -name apkanalyzer | sort -V | tail -1)
  echo "== code by package: bytes, methods, package"
  $tool dex packages --defined-only --proguard-mappings $1/app/build/outputs/mapping/release/mapping.txt $apk > /tmp/dex.txt
  awk '$1=="P" && $2=="d" {n=split($6,p,"."); if (n<=3) print $5, $3, $6}' /tmp/dex.txt | sort -rn | head -70
  echo "== and deeper"; awk '$1=="P" && $2=="d" {n=split($6,p,"."); if (n>=4 && n<=5 && $5>40000) print $5, $3, $6}' /tmp/dex.txt | sort -rn | head -70
  aapt=$(find $ANDROID_HOME/build-tools -name aapt2 | sort -V | tail -1)
  echo "== configurations of the resources"; $aapt dump configurations $apk | tr '\n' ' '
  echo; echo "== what bundletool says a phone downloads"
  [ -f /tmp/bundletool.jar ] || curl -sSL -o /tmp/bundletool.jar https://github.com/google/bundletool/releases/download/1.18.1/bundletool-all-1.18.1.jar
  rm -f /tmp/app.apks; java -jar /tmp/bundletool.jar build-apks --bundle=$bundle --output=/tmp/app.apks > /dev/null
  java -jar /tmp/bundletool.jar get-size total --apks=/tmp/app.apks --dimensions=ABI,SDK | sort | head -60
}
if [ -d ../before ]; then echo "##### BEFORE"; look ../before; fi
echo "##### AFTER"; look .

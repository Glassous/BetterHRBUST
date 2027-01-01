#!/usr/bin/env bash
# 拉取训练管线的全部外部依赖到 lib/ 与 fonts/ttf/（都不进 git，见 ../.gitignore）。
#
# - jcaptcha 1.0 及运行时依赖：Maven Central。imaging/servlet-api 是 POM 里的可选依赖，渲染用不到。
# - 字体：DejaVu 2.37 + Liberation 2.1.5，都是开源许可（DejaVu 许可 / SIL OFL 1.1），
#   是 Linux JDK 服务端的常见字体集，共 34 个 TTF，约 14MB。
set -euo pipefail
cd "$(dirname "$0")/.."
BASE="https://repo1.maven.org/maven2"

mkdir -p lib
for artifact in \
  "com/octo/captcha/jcaptcha/1.0/jcaptcha-1.0.jar" \
  "com/octo/captcha/jcaptcha-api/1.0/jcaptcha-api-1.0.jar" \
  "commons-logging/commons-logging/1.0.4/commons-logging-1.0.4.jar" \
  "commons-collections/commons-collections/3.2/commons-collections-3.2.jar"; do
  name="$(basename "$artifact")"
  if [[ -s "lib/$name" ]]; then echo "skip  $name"; continue; fi
  echo "fetch $name"
  curl -sfL --http1.1 -o "lib/$name" "$BASE/$artifact"
done

if [[ -d fonts/ttf && "$(ls fonts/ttf/*.ttf 2>/dev/null | wc -l)" -ge 34 ]]; then
  echo "skip  fonts (already present)"
else
  mkdir -p fonts/_dl
  echo "fetch dejavu-fonts-ttf-2.37.zip"
  curl -sfL --http1.1 -o fonts/_dl/dejavu.zip \
    "https://github.com/dejavu-fonts/dejavu-fonts/releases/download/version_2_37/dejavu-fonts-ttf-2.37.zip"
  echo "fetch liberation-fonts-ttf-2.1.5.tar.gz"
  curl -sfL --http1.1 -o fonts/_dl/liberation.tar.gz \
    "https://github.com/liberationfonts/liberation-fonts/files/7261482/liberation-fonts-ttf-2.1.5.tar.gz"
  rm -rf fonts/ttf fonts/_x && mkdir -p fonts/ttf fonts/_x
  unzip -oq fonts/_dl/dejavu.zip -d fonts/_x/dejavu
  tar xzf fonts/_dl/liberation.tar.gz -C fonts/_x
  find fonts/_x -iname '*.ttf' -exec cp {} fonts/ttf/ \;
  rm -rf fonts/_dl fonts/_x
  echo "fonts: $(ls fonts/ttf/*.ttf | wc -l) TTFs in fonts/ttf"
fi

# 补充字体：Noto Sans/Serif（粗无衬线 / 粗衬线）与 EB Garamond（旧式数字），
# 覆盖真实样本里出现但 DejaVu/Liberation 缺少的字形风格。全部 SIL OFL 1.1。
mkdir -p fonts/extra
for f in \
  "notofonts/noto-fonts/main/hinted/ttf/NotoSans/NotoSans-Regular|NotoSans-Regular.ttf" \
  "notofonts/noto-fonts/main/hinted/ttf/NotoSans/NotoSans-Bold|NotoSans-Bold.ttf" \
  "notofonts/noto-fonts/main/hinted/ttf/NotoSerif/NotoSerif-Regular|NotoSerif-Regular.ttf" \
  "notofonts/noto-fonts/main/hinted/ttf/NotoSerif/NotoSerif-Bold|NotoSerif-Bold.ttf" \
  "notofonts/noto-fonts/main/hinted/ttf/NotoSansMono/NotoSansMono-Regular|NotoSansMono-Regular.ttf" \
  "google/fonts/main/ofl/ebgaramond/EBGaramond%5Bwght%5D.ttf|EBGaramond.ttf"; do
  src="${f%%|*}"; name="${f##*|}"
  if [[ -s "fonts/extra/$name" ]]; then echo "skip  $name"; continue; fi
  echo "fetch $name"
  curl -sfL --http1.1 -o "fonts/extra/$name" "https://github.com/$src"
done
echo "extra fonts: $(ls fonts/extra/*.ttf 2>/dev/null | wc -l) TTFs in fonts/extra"

ls -la lib

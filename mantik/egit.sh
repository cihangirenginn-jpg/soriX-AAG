#!/bin/bash
# Runs in WSL: reads every lesson with the model, trains the layer, prints the exams.
#   wsl -e bash mantik/egit.sh <folder of the tools> <where katman.bin goes>
set -e; cd "$(dirname "$0")"; HERE=$PWD; DIL=$1; OUT=$2; W=~/mantik; mkdir -p $W
cp $DIL/cikti/mantik-pc $DIL/cikti/katman-pc $W/; chmod +x $W/*-pc
M=$W/model.gguf; [ -s $M ] || ln -f ~/ldm/Qwen3.5-0.8B-Q4_0.gguf $M 2>/dev/null || cp $DIL/model/Qwen3.5-0.8B-Q4_0.gguf $M
cut -d'|' -f3 dersler.txt | tr ';' '\n' > $W/dersler.yeni
for n in 1 2 3; do cut -d'|' -f1 sinav$n.txt > $W/sinav$n.yeni; done
cd $W
# Reading takes over a minute, so it is only done for sentences that changed.
fresh() { cmp -s $1.yeni $1.soz && [ -s $1.vek ]; }
if ! fresh dersler; then
  rm -f dersler.vek; split -n l/4 -d dersler.yeni parca.
  for i in 0 1 2 3; do ./mantik-pc model.gguf -vektor parca$i.vek 4 < parca.0$i & p[$i]=$!; done; for i in 0 1 2 3; do wait ${p[$i]}; done
  { head -c 4 parca0.vek; for i in 0 1 2 3; do tail -c +5 parca$i.vek; done; } > dersler.vek; mv dersler.yeni dersler.soz
fi
for n in 1 2 3; do fresh sinav$n || { ./mantik-pc model.gguf -vektor sinav$n.vek 16 < sinav$n.yeni; mv sinav$n.yeni sinav$n.soz; }; done
echo "okundu $SECONDS sn"
./katman-pc $HERE/dersler.txt dersler.vek katman.bin $HERE/sinav1.txt sinav1.vek $HERE/sinav2.txt sinav2.vek $HERE/sinav3.txt sinav3.vek
cp katman.bin $OUT; echo "bitti $SECONDS sn"

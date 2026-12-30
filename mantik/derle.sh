#!/bin/bash
# Builds the program for the phone (arm64) and for the computer (x86_64, runs in WSL).
# DIL = folder with llama.cpp sources, NDK = Android NDK, ARM and PC = llama.cpp builds as static libraries.
set -e; cd "$(dirname "$0")"
: "${DIL:?folder with kaynak/llama.cpp-b13810}" "${NDK:?folder of the Android NDK}"
B=$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin; S=$DIL/kaynak/llama.cpp-b13810; OUT=$DIL/cikti; mkdir -p $OUT
one() { $B/clang++.exe --target=$1-linux-android29 -O2 -std=c++17 -Wno-deprecated-declarations $5 -I$S/include -I$S/ggml/include mantik.cpp $6 -o $2 $3/src/libllama.a $3/ggml/src/libggml.a $3/ggml/src/libggml-cpu.a $3/ggml/src/libggml-base.a $4 -lm -ldl; }
one aarch64 $OUT/libmantik.so ${ARM:-C:/ldm} -llog -static-libstdc++ & a=$!
one x86_64 $OUT/mantik-pc ${PC:-C:/ldx} "" -static $DIL/stub.cpp & b=$!
$B/clang++.exe --target=x86_64-linux-android29 -O3 -ffast-math -march=haswell -std=c++17 -static katman.cpp -o $OUT/katman-pc & c=$!
wait $a; wait $b; wait $c
$B/llvm-strip.exe $OUT/libmantik.so; ls -l $OUT

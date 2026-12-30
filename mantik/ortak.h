// What the program on the phone and the training on the computer must do in exactly the same way.
#pragma once
#include <cmath>
#include <cstdint>
#include <string>
#include <vector>
typedef std::vector<float> V;
static const int LETTERS = 4096;
// The beginning shows the model what kind of answer we are after. It is read once and kept.
static const char * const HEAD = "odam karanlık -> feneri aç\ntelefon çalınca duymuyorum -> zil sesini aç\nyemek yandı -> yok\n";
static const char * const TAIL = " ->";
static void unit(V & v) { double s = 0; for (float x : v) s += x * x; s = sqrt(s) + 1e-9; for (float & x : v) x /= s; }
// Pieces of three to five letters, so a word that was heard a little wrong still looks like itself.
static V letters(const std::string & s) {
    V x(LETTERS); std::vector<std::string> u{" "};
    for (size_t i = 0; i < s.size();) { unsigned char c = s[i]; int n = c < 0x80 ? 1 : c < 0xe0 ? 2 : c < 0xf0 ? 3 : 4; u.push_back(s.substr(i, n)); i += n; }
    u.push_back(" ");
    for (int n = 3; n <= 5; n++) for (size_t i = 0; i + n <= u.size(); i++) {
        uint32_t h = 2166136261u; for (int k = 0; k < n; k++) for (unsigned char c : u[i + k]) h = (h ^ c) * 16777619u;
        x[h % LETTERS] += 1;
    }
    unit(x); return x;
}

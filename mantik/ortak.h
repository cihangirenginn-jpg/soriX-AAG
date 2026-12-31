// What the program on the phone and the training on the computer must do in exactly the same way.
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <map>
#include <sstream>
#include <string>
#include <thread>
#include <vector>
typedef std::vector<float> V;
typedef std::vector<std::string> Words;
static const int LETTERS = 4096;
// The beginning shows the model what kind of answer we are after. It is read once and kept.
static const char * const HEAD = "odam karanlık -> feneri aç\ntelefon çalınca duymuyorum -> zil sesini aç\nyemek yandı -> yok\n";
static const char * const TAIL = " ->";
static void unit(V & v) { double s = 0; for (float x : v) s += x * x; s = sqrt(s) + 1e-9; for (float & x : v) x /= s; }
static float dot(const float * a, const float * b, int n) { float s = 0; for (int i = 0; i < n; i++) s += a[i] * b[i]; return s; }
static Words split(const std::string & s, char c) { Words r; std::stringstream i(s); std::string t; while (getline(i, t, c)) r.push_back(t); return r; }
static Words lines(const std::string & path) { std::ifstream f(path); Words r; std::string l; while (getline(f, l)) { if (!l.empty() && l.back() == '\r') l.pop_back(); if (!l.empty()) r.push_back(l); } return r; }
// Pieces of three to five letters, so a word that was heard a little wrong still looks like itself.
static V letters(const std::string & s) {
    V x(LETTERS); Words u{" "};
    for (size_t i = 0; i < s.size();) { unsigned char c = s[i]; int n = c < 0x80 ? 1 : c < 0xe0 ? 2 : c < 0xf0 ? 3 : 4; u.push_back(s.substr(i, n)); i += n; }
    u.push_back(" ");
    for (int n = 3; n <= 5; n++) for (size_t i = 0; i + n <= u.size(); i++) {
        uint32_t h = 2166136261u; for (int k = 0; k < n; k++) for (unsigned char c : u[i + k]) h = (h ^ c) * 16777619u;
        x[h % LETTERS] += 1;
    }
    unit(x); return x;
}
static void num(std::ostream & o, int32_t n) { o.write((const char *) &n, 4); }
static int32_t num(std::istream & i) { int32_t n = 0; i.read((char *) &n, 4); return n; }
static void text(std::ostream & o, const std::string & s) { num(o, s.size()); o.write(s.data(), s.size()); }
static std::string text(std::istream & i) { int n = num(i); std::string s(n > 0 && n < 2000 ? n : 0, 0); i.read(&s[0], s.size()); return s; }
static void many(std::ostream & o, const V & v) { o.write((const char *) v.data(), v.size() * 4); }
static void many(std::istream & i, V & v) { i.read((char *) v.data(), v.size() * 4); }
// The numbers of the model come in two halves. Each is centred, evened out and made one long.
struct Even {
    V shift, scale;
    void learn(const std::vector<V> & x) {
        const int d = x[0].size(); shift.assign(d, 0); scale.assign(d, 0);
        for (auto & v : x) for (int i = 0; i < d; i++) shift[i] += v[i] / x.size();
        for (auto & v : x) for (int i = 0; i < d; i++) scale[i] += (v[i] - shift[i]) * (v[i] - shift[i]) / x.size();
        for (float & s : scale) s = 1 / (sqrt(s) + 1e-5f);
    }
    void fit(V & x) const { const int D = shift.size() / 2; for (int h = 0; h < 2; h++) { double s = 0; for (int i = h * D; i < (h + 1) * D; i++) { x[i] = (x[i] - shift[i]) * scale[i]; s += x[i] * x[i]; } s = sqrt(s) + 1e-9; for (int i = h * D; i < (h + 1) * D; i++) x[i] /= s; } }
};
// Same meaning: 1 for the same sentence, around 0 for two that have nothing to do with each other.
static float near(const V & a, const V & b) { return dot(a.data(), b.data(), std::min(a.size(), b.size())) / 2; }
// How well a sentence fits what is different after a command. A command may have several such lines:
// the best one counts most, all of them together a little. The letters help where both use the same word.
// The shares were measured with 718 sentences whose commands had been given no lessons.
static float fits(const V & x, const V & gx, const V & r, const V & gr) {
    const int D = x.size() / 2; return 0.35f * dot(x.data(), r.data(), D) + 0.65f * dot(x.data() + D, r.data() + D, D) + 0.5f * dot(gx.data(), gr.data(), LETTERS);
}
static const float TOGETHER = 0.4f;
struct Layer {
    static const int32_t KIND = 0x314e4d50;
    int D = 0; Even even; Words name, says; V step, bias; std::vector<std::vector<int8_t>> w;
    int width() const { return 2 * D + LETTERS; }
    bool read(const std::string & path) {
        std::ifstream f(path, std::ios::binary); if (num(f) != KIND) return false; D = num(f); const int C = num(f); if (D < 1 || D > 8192 || C < 1 || C > 2000) return false;
        even.shift.resize(2 * D); even.scale.resize(2 * D); many(f, even.shift); many(f, even.scale); name.resize(C); says.resize(C); step.resize(C); bias.resize(C); w.assign(C, std::vector<int8_t>(width()));
        for (int k = 0; k < C; k++) { name[k] = text(f); says[k] = text(f); f.read((char *) &step[k], 4); f.read((char *) &bias[k], 4); f.read((char *) w[k].data(), width()); }
        return (bool) f;
    }
    bool write(const std::string & path) const {
        std::ofstream o(path, std::ios::binary); num(o, KIND); num(o, D); num(o, name.size()); many(o, even.shift); many(o, even.scale);
        for (size_t k = 0; k < name.size(); k++) { text(o, name[k]); text(o, says[k]); o.write((const char *) &step[k], 4); o.write((const char *) &bias[k], 4); o.write((const char *) w[k].data(), width()); }
        o.close(); return (bool) o;
    }
    // [x] is evened out already and has its letters behind it.
    int pick(const V & x, float & sure) const {
        int best = 0; const int C = name.size(); V z(C); for (int k = 0; k < C; k++) { float s = 0; for (int j = 0; j < width(); j++) s += w[k][j] * x[j]; z[k] = s * step[k] + bias[k]; if (z[k] > z[best]) best = k; }
        double sum = 0; for (float r : z) sum += exp(r - z[best]); sure = 1 / sum; return best;
    }
    void take(const std::vector<V> & full) {
        const int d = width(); w.assign(full.size(), std::vector<int8_t>(d)); step.resize(full.size()); bias.resize(full.size());
        for (size_t k = 0; k < full.size(); k++) { float mx = 1e-9; for (int j = 0; j < d; j++) mx = std::max(mx, std::fabs(full[k][j])); step[k] = mx / 127; bias[k] = full[k][d]; for (int j = 0; j < d; j++) w[k][j] = lround(full[k][j] / step[k]); }
    }
};
// Softmax over the commands, by plain gradient descent. [weight] is how much a lesson counts, 0 leaves it out.
static std::vector<V> train(const std::vector<V> & x, const std::vector<int> & y, const V & weight, int C, int from, int threads) {
    const int d = x[0].size(), N = x.size(); std::vector<V> W(C, V(d + 1));
    for (int it = 0; it < 160; it++) {
        std::vector<std::vector<V>> G(threads); std::vector<std::thread> t;
        for (int h = 0; h < threads; h++) t.emplace_back([&, h] { auto & g = G[h]; g.assign(C, V(d + 1)); V z(C);
            for (int i = h; i < N; i += threads) { if (weight[i] == 0) continue; const float * q = x[i].data(); float mx = -1e9, su = 0;
                for (int k = 0; k < C; k++) { z[k] = W[k][d] + dot(W[k].data() + from, q + from, d - from); mx = std::max(mx, z[k]); }
                for (float & r : z) su += r = exp(r - mx);
                for (int k = 0; k < C; k++) { float e = (z[k] / su - (y[i] == k)) * weight[i]; if (std::fabs(e) < 1e-3) continue; float * o = g[k].data(); for (int j = from; j < d; j++) o[j] += e * q[j]; o[d] += e; } } });
        for (auto & r : t) r.join();
        for (int k = 0; k < C; k++) for (int h = 0; h < threads; h++) for (int j = 0; j <= d; j++) W[k][j] -= 1.5f * G[h][k][j] / 20;
        for (int k = 0; k < C; k++) for (int j = 0; j <= d; j++) W[k][j] *= 1 - 1.5f * 0.0005f;
    }
    return W;
}
// Sentences with the numbers of the model, small enough to travel with the app. One byte a number.
struct Shelf {
    static const int32_t KIND = 0x31465253; int D = 0; Words tag, said; std::vector<V> x;
    bool write(const std::string & path) const {
        std::ofstream o(path, std::ios::binary); num(o, KIND); num(o, D); num(o, said.size());
        for (size_t i = 0; i < said.size(); i++) { text(o, tag[i]); text(o, said[i]); for (int h = 0; h < 2; h++) { float mx = 1e-9; for (int j = h * D; j < (h + 1) * D; j++) mx = std::max(mx, std::fabs(x[i][j])); float s = mx / 127; o.write((const char *) &s, 4); for (int j = h * D; j < (h + 1) * D; j++) { int8_t q = lround(x[i][j] / s); o.write((const char *) &q, 1); } } }
        o.close(); return (bool) o;
    }
    bool read(const std::string & path) {
        std::ifstream f(path, std::ios::binary); if (num(f) != KIND) return false; D = num(f); const int n = num(f); if (D < 1 || D > 8192 || n < 0 || n > 100000) return false; std::vector<int8_t> q(D);
        for (int i = 0; i < n; i++) { tag.push_back(text(f)); said.push_back(text(f)); V v(2 * D); for (int h = 0; h < 2; h++) { float s = 0; f.read((char *) &s, 4); f.read((char *) q.data(), D); for (int j = 0; j < D; j++) v[h * D + j] = q[j] * s; } if (!f) return false; x.push_back(v); }
        return true;
    }
};

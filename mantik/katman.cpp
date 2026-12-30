// Trains the layer on the computer.  katman dersler.txt dersler.vek katman.bin sinav.txt sinav.vek ...
// Lessons: command|words the assistant itself understands|sentence;sentence   Exam: sentence|command;command
// Every fifth lesson is hidden in turn, which tells how sure is sure enough. The exams only confirm it.
#include "ortak.h"
#include <algorithm>
#include <cstdio>
#include <fstream>
#include <sstream>
#include <thread>
using namespace std;
struct Set { vector<string> said; vector<V> x; }; static int D;
static void vectors(const char * p, Set & s) { ifstream f(p, ios::binary); f.read((char *) &D, 4); for (auto & t : s.said) { V x(2 * D); f.read((char *) x.data(), 8 * D); V g = letters(t); x.insert(x.end(), g.begin(), g.end()); s.x.push_back(x); } if (!f) { puts("vektor eksik"); exit(1); } }
static vector<string> split(const string & s, char c) { vector<string> r; stringstream i(s); string t; while (getline(i, t, c)) r.push_back(t); return r; }
int main(int c, char ** a) {
    vector<string> name, says; vector<int> y; Set L; string l; { ifstream f(a[1]); while (getline(f, l)) { auto p = split(l, '|'); if (p.size() < 3) continue; name.push_back(p[0]); says.push_back(p[1]); for (auto & s : split(p[2], ';')) { L.said.push_back(s); y.push_back(name.size() - 1); } } }
    vectors(a[2], L); const int C = name.size(), N = y.size(), d = 2 * D + LETTERS; V shift(2 * D), scale(2 * D);
    for (auto & x : L.x) for (int i = 0; i < 2 * D; i++) shift[i] += x[i] / N; for (auto & x : L.x) for (int i = 0; i < 2 * D; i++) scale[i] += (x[i] - shift[i]) * (x[i] - shift[i]) / N; for (float & s : scale) s = 1 / (sqrt(s) + 1e-5f);
    auto fit = [&](V & x) { for (int h = 0; h < 2; h++) { double s = 0; for (int i = h * D; i < (h + 1) * D; i++) { x[i] = (x[i] - shift[i]) * scale[i]; s += x[i] * x[i]; } for (int i = h * D; i < (h + 1) * D; i++) x[i] /= sqrt(s) + 1e-9; } };
    for (auto & x : L.x) fit(x);
    auto train = [&](int skip, bool model) { vector<V> W(C, V(d + 1)); const int from = model ? 0 : 2 * D; for (int it = 0; it < 160; it++) { vector<V> G(C, V(d + 1)); for (int i = 0; i < N; i++) { if (i % 5 == skip) continue; const float * x = L.x[i].data(); V z(C); float mx = -1e9, su = 0; for (int k = 0; k < C; k++) { float s = W[k][d]; const float * w = W[k].data(); for (int j = from; j < d; j++) s += w[j] * x[j]; mx = max(mx, z[k] = s); } for (float & q : z) su += q = exp(q - mx); for (int k = 0; k < C; k++) { float g = z[k] / su - (y[i] == k); if (fabs(g) < 1e-3) continue; float * o = G[k].data(); for (int j = from; j < d; j++) o[j] += g * x[j]; o[d] += g; } } for (int k = 0; k < C; k++) for (int j = 0; j <= d; j++) W[k][j] -= 1.5f * (G[k][j] / 20 + 0.0005f * W[k][j]); } return W; };
    auto guess = [&](vector<V> & W, const V & x, float & p) { int b = 0; V z(C); for (int k = 0; k < C; k++) { z[k] = W[k][d]; for (int j = 0; j < d; j++) z[k] += W[k][j] * x[j]; if (z[k] > z[b]) b = k; } double s = 0; for (float q : z) s += exp(q - z[b]); p = 1 / s; return b; };
    struct Seen { float p; bool right, acts; }; vector<vector<Seen>> hidden(10); vector<vector<V>> full(2); vector<thread> t; vector<string> wrong(5);
    for (int m = 0; m < 2; m++) { t.emplace_back([&, m] { full[m] = train(-1, m); }); for (int s = 0; m && s < 5; s++) t.emplace_back([&, m, s] { auto W = train(s, m); for (int i = s; i < N; i += 5) { float p; int g = guess(W, L.x[i], p); hidden[m * 5 + s].push_back({p, g == y[i], name[g] != "-"}); if (m && g != y[i] && p > 0.6) wrong[s] += "   ! " + L.said[i] + " (" + name[y[i]] + ") => " + name[g] + "\n"; } }); }
    for (auto & x : t) x.join();
    auto report = [&](const char * title, vector<Seen> v) { int r = 0; for (auto & e : v) r += e.right; printf("%s: %d/%zu", title, r, v.size()); for (float at : {0.3f, 0.4f, 0.5f, 0.6f, 0.8f}) { int g = 0, b = 0; for (auto & e : v) if (e.acts && e.p >= at) (e.right ? g : b)++; printf(" | >=%.1f %d dogru %d yanlis", at, g, b); } puts(""); };
    printf("%d ders, %d komut\n", N, C); for (int m = 0; m < 2; m++) { vector<Seen> v; for (int s = 0; s < 5; s++) v.insert(v.end(), hidden[m * 5 + s].begin(), hidden[m * 5 + s].end()); if (m) report("MODELLE, gizlenen dersler", v); }
    for (int e = 4; e + 1 < c; e += 2) { Set E; vector<string> want; ifstream f(a[e]); while (getline(f, l)) { auto p = split(l, '|'); if (p.size() < 2) continue; E.said.push_back(p[0]); want.push_back(";" + p[1] + ";"); } vectors(a[e + 1], E); for (auto & x : E.x) fit(x);
        for (int m = 0; m < 2; m++) { vector<Seen> v; string out; for (size_t i = 0; i < want.size(); i++) { float p; int g = guess(full[m], E.x[i], p); bool r = want[i].find(";" + name[g] + ";") != string::npos; v.push_back({p, r, name[g] != "-"}); char b[400]; snprintf(b, 400, "   %s %.2f %s => %s\n", r ? "+" : "X", p, E.said[i].c_str(), name[g].c_str()); if (m && !r) out += b; } report((string(m ? "MODELLE, " : "MODELSIZ, ") + a[e]).c_str(), v); printf("%s", out.c_str()); } }
    for (auto & s : wrong) printf("%s", s.c_str());
    ofstream o(a[3], ios::binary); auto num = [&](int32_t n) { o.write((const char *) &n, 4); }; auto text = [&](const string & s) { num(s.size()); o.write(s.data(), s.size()); };
    num(0x314e4d50); num(D); num(C); o.write((const char *) shift.data(), 8 * D); o.write((const char *) scale.data(), 8 * D);
    for (int k = 0; k < C; k++) { auto & w = full[1][k]; float mx = 1e-9; for (int j = 0; j < d; j++) mx = max(mx, fabs(w[j])); float st = mx / 127; text(name[k]); text(says[k]); o.write((const char *) &st, 4); o.write((const char *) &w[d], 4); for (int j = 0; j < d; j++) { int8_t q = lround(w[j] / st); o.write((const char *) &q, 1); } }
}

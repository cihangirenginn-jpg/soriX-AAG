// Trains the layer on the computer.  katman dersler.txt dersler.vek sonuclar.txt sonuclar.vek out-folder sinav.txt sinav.vek ...
// Lessons: command|words the assistant itself understands|sentence;sentence   Exam: sentence|command;command
// Results: name|words|what is different afterwards. Nobody has to give lessons for a command that has one.
// Writes katman.bin, sonuc.bin, and dersler.bin and sinav.bin for the night school on the phone.
// Every fifth lesson is hidden in turn, which tells how sure is sure enough. The exams only confirm it.
#include "ortak.h"
#include <cstdio>
using namespace std;
struct Set { Words said; vector<V> x; }; static int D;
static void vectors(const char * p, Set & s) { ifstream f(p, ios::binary); D = num(f); for (size_t i = 0; i < s.said.size(); i++) { V x(2 * D); many(f, x); s.x.push_back(x); } if (!f) { printf("vektor eksik: %s\n", p); exit(1); } }
int main(int c, char ** a) {
    Layer layer; vector<int> y; Set L; for (auto & l : lines(a[1])) { auto p = split(l, '|'); if (p.size() < 3) continue; layer.name.push_back(p[0]); layer.says.push_back(p[1]); for (auto & s : split(p[2], ';')) { L.said.push_back(s); y.push_back(layer.name.size() - 1); } }
    vectors(a[2], L); layer.D = D; layer.even.learn(L.x); const int C = layer.name.size(), N = y.size(); const string out = string(a[5]) + "/";
    vector<V> x; Shelf keep; keep.D = D; for (int i = 0; i < N; i++) { layer.even.fit(L.x[i]); keep.tag.push_back(layer.name[y[i]]); keep.said.push_back(L.said[i]); keep.x.push_back(L.x[i]); x.push_back(L.x[i]); V g = letters(L.said[i]); x.back().insert(x.back().end(), g.begin(), g.end()); }
    keep.write(out + "dersler.bin");
    { Shelf r; Set R; for (auto & l : lines(a[3])) { auto p = split(l, '|'); if (p.size() < 3) continue; r.tag.push_back(p[1]); r.said.push_back(p[2]); R.said.push_back(p[2]); } vectors(a[4], R); Even e; e.learn(R.x); for (auto & v : R.x) e.fit(v); r.D = D; r.x = R.x; r.write(out + "sonuc.bin"); printf("%zu sonuc\n", r.said.size()); }
    auto guess = [&](vector<V> & W, const V & q, float & p) { int b = 0, d = q.size(); V z(C); for (int k = 0; k < C; k++) { z[k] = W[k][d] + dot(W[k].data(), q.data(), d); if (z[k] > z[b]) b = k; } double s = 0; for (float r : z) s += exp(r - z[b]); p = 1 / s; return b; };
    struct Seen { float p; bool right, acts; }; vector<vector<Seen>> hidden(5); vector<vector<V>> full(2); vector<thread> t; Words wrong(5);
    for (int m = 0; m < 2; m++) t.emplace_back([&, m] { full[m] = train(x, y, V(N, 1), C, m ? 0 : 2 * D, 2); });
    for (int s = 0; s < 5; s++) t.emplace_back([&, s] { V w(N, 1); for (int i = s; i < N; i += 5) w[i] = 0; auto W = train(x, y, w, C, 0, 2); for (int i = s; i < N; i += 5) { float p; int g = guess(W, x[i], p); hidden[s].push_back({p, g == y[i], layer.name[g] != "-"}); if (g != y[i] && p > 0.6) wrong[s] += "   ! " + L.said[i] + " (" + layer.name[y[i]] + ") => " + layer.name[g] + "\n"; } });
    for (auto & r : t) r.join();
    auto report = [&](const char * title, vector<Seen> v) { int r = 0; for (auto & e : v) r += e.right; printf("%s: %d/%zu", title, r, v.size()); for (float at : {0.3f, 0.4f, 0.5f, 0.6f, 0.8f}) { int g = 0, b = 0; for (auto & e : v) if (e.acts && e.p >= at) (e.right ? g : b)++; printf(" | >=%.1f %d dogru %d yanlis", at, g, b); } puts(""); };
    printf("%d ders, %d komut\n", N, C); { vector<Seen> v; for (auto & h : hidden) v.insert(v.end(), h.begin(), h.end()); report("MODELLE, gizlenen dersler", v); }
    Shelf tests; tests.D = D;
    for (int e = 6; e + 1 < c; e += 2) { Set E; Words want; for (auto & l : lines(a[e])) { auto p = split(l, '|'); if (p.size() < 2) continue; E.said.push_back(p[0]); want.push_back(p[1]); } vectors(a[e + 1], E);
        for (size_t i = 0; i < want.size(); i++) { layer.even.fit(E.x[i]); tests.tag.push_back(want[i]); tests.said.push_back(E.said[i]); tests.x.push_back(E.x[i]); V g = letters(E.said[i]); E.x[i].insert(E.x[i].end(), g.begin(), g.end()); }
        for (int m = 0; m < 2; m++) { vector<Seen> v; string text; for (size_t i = 0; i < want.size(); i++) { float p; int g = guess(full[m], E.x[i], p); bool r = (";" + want[i] + ";").find(";" + layer.name[g] + ";") != string::npos; v.push_back({p, r, layer.name[g] != "-"}); char b[400]; snprintf(b, 400, "   %s %.2f %s => %s\n", r ? "+" : "X", p, E.said[i].c_str(), layer.name[g].c_str()); if (m && !r) text += b; } report((string(m ? "MODELLE, " : "MODELSIZ, ") + a[e]).c_str(), v); printf("%s", text.c_str()); } }
    for (auto & s : wrong) printf("%s", s.c_str());
    tests.write(out + "sinav.bin"); layer.take(full[1]); layer.write(out + "katman.bin");
}

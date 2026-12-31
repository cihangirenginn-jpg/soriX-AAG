// The reasoning of the assistant: a small language model reads a sentence nobody taught it. A trained
// layer picks a command, the results of all commands are compared with it, and so are the sentences
// the user has taught. It can only choose from these, it cannot make anything up.
//   mantik model katman sonuc hafiza.txt hafiza.bin threads
//       writes its number and "hazir", then reads a sentence per line and answers
//       "sure<TAB>command<TAB>words", then "H<TAB>alike<TAB>words" for the nearest taught sentence
//       and "S<TAB>alike<TAB>words" for the nearest results. A line "<TAB>" reads hafiza.txt again.
//   mantik model -gece katman dersler sinav sonuc hafiza.txt hafiza.bin eksik.txt yeni threads
//       the night school: learns the user's sentences, trains the layer with them, keeps the new one
//       only when it passes the same exam, and thinks once more about what it did not understand.
//   mantik model -vektor out threads writes what the model makes of every line, for the training
// It ends when its input ends, so it can never outlive the app.
#include "llama.h"
#include "ortak.h"
#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <memory>
#include <sys/resource.h>
#include <unistd.h>
using namespace std;
static const float SURE = 0.45f; // The same as Reason.SURE: from here on the user is asked.
struct Mind {
    llama_model * model = nullptr; llama_context * ctx = nullptr; const llama_vocab * v = nullptr; llama_memory_t mem = nullptr; int D = 0; vector<llama_token> head; V base;
    ~Mind() { if (ctx) llama_free(ctx); if (model) llama_model_free(model); }
    vector<llama_token> tokens(const string & p) { vector<llama_token> t(p.size() + 8); t.resize(max(0, llama_tokenize(v, p.data(), p.size(), t.data(), t.size(), false, true))); return t; }
    bool read(const vector<llama_token> & t, int pos, int seq, V & sum, V & last) {
        llama_batch b = llama_batch_init(t.size(), 0, 1); b.n_tokens = t.size();
        for (size_t i = 0; i < t.size(); i++) { b.token[i] = t[i]; b.pos[i] = pos + i; b.n_seq_id[i] = 1; b.seq_id[i][0] = seq; b.logits[i] = 1; }
        bool ok = !llama_decode(ctx, b);
        if (ok) for (size_t i = 0; i < t.size(); i++) { float * e = llama_get_embeddings_ith(ctx, i); for (int k = 0; k < D; k++) sum[k] += e[k]; last.assign(e, e + D); }
        llama_batch_free(b); return ok;
    }
    bool open(const char * path, int threads) {
        model = llama_model_load_from_file(path, llama_model_default_params()); if (!model) return false;
        v = llama_model_get_vocab(model); auto cp = llama_context_default_params();
        cp.n_ctx = 512; cp.n_batch = cp.n_ubatch = 512; cp.n_seq_max = 2; cp.kv_unified = true; cp.embeddings = true;
        cp.pooling_type = LLAMA_POOLING_TYPE_NONE; cp.n_threads = cp.n_threads_batch = threads;
        ctx = llama_init_from_model(model, cp); if (!ctx) return false;
        mem = llama_get_memory(ctx); D = llama_model_n_embd(model); head = tokens(HEAD); base.assign(D, 0); V x; return read(head, 0, 0, base, x);
    }
    // Both halves of what it makes of a sentence, one behind the other.
    bool look(const string & s, V & x) {
        auto t = tokens(s + TAIL); if (t.empty() || t.size() > 200) return false;
        llama_memory_seq_rm(mem, 1, -1, -1); llama_memory_seq_cp(mem, 0, 1, -1, -1);
        V mean = base, last; if (!read(t, head.size(), 1, mean, last)) return false; unit(mean); unit(last);
        x = mean; x.insert(x.end(), last.begin(), last.end()); return true;
    }
};
// The sentences the user has taught: "said<TAB>words<TAB>words of the layer". What the model makes of them is kept in a file.
struct Own {
    Words said, means, says; vector<V> x; string list, file;
    // At most [most] new ones, the rest waits for the night. False when something is missing.
    bool load(Mind & m, const Even & even, int most) {
        map<string, V> known; { Shelf s; if (s.read(file) && s.D == m.D) for (size_t i = 0; i < s.said.size(); i++) known[s.said[i]] = s.x[i]; }
        said.clear(); means.clear(); says.clear(); x.clear(); bool fresh = false, all = true;
        for (auto & l : lines(list)) { auto p = split(l, '\t'); if (p.size() < 3) continue; auto it = known.find(p[0]); V v;
            if (it != known.end()) v = it->second; else { if (most-- <= 0 || !m.look(p[0], v)) { all = false; continue; } even.fit(v); fresh = true; }
            said.push_back(p[0]); means.push_back(p[1]); says.push_back(p[2]); x.push_back(v); }
        if (fresh || known.size() != said.size()) { Shelf s; s.D = m.D; s.tag = means; s.said = said; s.x = x; string part = file + ".yeni"; if (s.write(part)) rename(part.c_str(), file.c_str()); }
        return all;
    }
};
static V whole(const V & x, const string & s) { V q = x, g = letters(s); q.insert(q.end(), g.begin(), g.end()); return q; }
static string answer(const Layer & layer, const Shelf & results, const Own & own, const V & x, const string & said) {
    float sure; int k = layer.pick(whole(x, said), sure); char b[64]; snprintf(b, 64, "%.3f", sure); string out = string(b) + "\t" + layer.name[k] + "\t" + layer.says[k];
    int best = -1; float like = -1; for (size_t i = 0; i < own.x.size(); i++) { float s = near(own.x[i], x); if (s > like) { like = s; best = i; } }
    if (best >= 0) { snprintf(b, 64, "\tH\t%.3f\t", like); out += b + own.means[best]; }
    struct Sum { float best = -9, all = 0; int n = 0; }; map<string, Sum> by; const V g = letters(said);
    for (size_t i = 0; i < results.x.size(); i++) { const float s = fits(x, g, results.x[i], letters(results.said[i])); Sum & t = by[results.tag[i]]; t.best = max(t.best, s); t.all += s; t.n++; }
    vector<pair<float, string>> r; for (auto & t : by) r.push_back({(1 - TOGETHER) * t.second.best + TOGETHER * t.second.all / t.second.n, t.first}); sort(r.rbegin(), r.rend());
    for (size_t i = 0; i < r.size() && i < 5; i++) { snprintf(b, 64, "\tS\t%.3f\t", r[i].first); out += b + r[i].second; }
    return out;
}
struct Score { int good = 0, bad = 0; };
static Score exam(const Layer & l, const Shelf & s) {
    Score r; for (size_t i = 0; i < s.said.size(); i++) { float p; int k = l.pick(whole(s.x[i], s.said[i]), p); const bool acts = l.name[k] != "-" && p >= SURE, right = (";" + s.tag[i] + ";").find(";" + l.name[k] + ";") != string::npos;
        if (acts) (right ? r.good : r.bad)++; else if (s.tag[i] == "-") r.good++; }
    return r;
}
static Score exam(const Layer & l, const Own & o) { Score r; for (size_t i = 0; i < o.said.size(); i++) { float p; int k = l.pick(whole(o.x[i], o.said[i]), p); if (l.name[k] != "-" && p >= SURE) (l.says[k] == o.says[i] ? r.good : r.bad)++; } return r; }
static int night(int c, char ** a) {
    if (c < 12) return 1; const int threads = atoi(a[c - 1]); Layer old; Shelf lessons, tests, results; Own own; own.list = a[7]; own.file = a[8];
    if (!old.read(a[3]) || !lessons.read(a[4]) || !tests.read(a[5]) || !results.read(a[6])) return 5;
    Words open = lines(a[9]); vector<V> asked;
    { Mind m; if (!m.open(a[1], threads)) return 2; if (m.D != old.D || lessons.D != old.D) return 5; own.load(m, old.even, 1000); for (auto & s : open) { V x; if (!m.look(s, x)) x.assign(2 * m.D, 0); else old.even.fit(x); asked.push_back(x); } }
    printf("soz\t%zu\n", own.said.size()); fflush(stdout);
    Layer now = old; bool better = false;
    if (!own.said.empty()) {
        map<string, int> at, by; for (size_t k = 0; k < now.name.size(); k++) { at[now.name[k]] = k; if (!now.says[k].empty()) by[now.says[k]] = k; }
        vector<V> x; vector<int> y; V weight; for (size_t i = 0; i < lessons.said.size(); i++) { auto k = at.find(lessons.tag[i]); if (k == at.end()) continue; x.push_back(whole(lessons.x[i], lessons.said[i])); y.push_back(k->second); weight.push_back(1); }
        // What the user said counts more than what we thought up.
        for (size_t i = 0; i < own.said.size(); i++) { auto k = by.find(own.says[i]); if (k == by.end()) { k = by.emplace(own.says[i], now.name.size()).first; now.name.push_back("+" + own.says[i]); now.says.push_back(own.says[i]); } x.push_back(whole(own.x[i], own.said[i])); y.push_back(k->second); weight.push_back(3); }
        now.take(train(x, y, weight, now.name.size(), 0, threads));
        Score e0 = exam(old, tests), e1 = exam(now, tests), o0 = exam(old, own), o1 = exam(now, own);
        better = e1.good >= e0.good - 2 && e1.bad <= e0.bad + 1 && o1.good > o0.good && o1.bad <= o0.bad;
        printf("sinav\t%zu\t%d\t%d\t%d\t%d\n", tests.said.size(), e0.good, e0.bad, e1.good, e1.bad); printf("kendi\t%zu\t%d\t%d\t%d\t%d\n", own.said.size(), o0.good, o0.bad, o1.good, o1.bad);
        if (better) { string part = string(a[10]) + ".yarim"; better = now.write(part) && !rename(part.c_str(), a[10]); }
        printf("sonuc\t%s\n", better ? "yeni" : "eski"); fflush(stdout);
    }
    for (size_t i = 0; i < open.size(); i++) printf("fikir\t%s\t%s\n", open[i].c_str(), answer(better ? now : old, results, own, asked[i], open[i]).c_str());
    puts("bitti"); return 0;
}
int main(int c, char ** a) {
    if (c < 5) return 1;
    // It is started while the user still speaks. Writing that down comes first.
    setpriority(PRIO_PROCESS, 0, 10);
    llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr); llama_backend_init();
    // The app holds us by this number while it needs the processor for itself.
    if (strcmp(a[2], "-vektor")) { printf("%d\n", getpid()); fflush(stdout); }
    if (!strcmp(a[2], "-gece")) { setpriority(PRIO_PROCESS, 0, 19); return night(c, a); }
    const int threads = atoi(a[c - 1]); Mind m; if (!m.open(a[1], threads)) return 2; string line; V x;
    if (!strcmp(a[2], "-vektor")) {
        ofstream out(a[3], ios::binary); num(out, m.D);
        while (getline(cin, line)) { if (!m.look(line, x)) return 4; many(out, x); }
        return 0;
    }
    if (c < 7) return 1;
    Layer layer; if (!layer.read(a[2]) || layer.D != m.D) return 5;
    Shelf results; if (!results.read(a[3])) results = Shelf(); Own own; own.list = a[4]; own.file = a[5]; own.load(m, layer.even, 2);
    setpriority(PRIO_PROCESS, 0, 0);
    puts("hazir"); fflush(stdout);
    while (getline(cin, line)) {
        if (line == "\t") { own.load(m, layer.even, 2); continue; }
        if (!m.look(line, x)) { puts("0\t-\t"); fflush(stdout); continue; }
        layer.even.fit(x); puts(answer(layer, results, own, x, line).c_str()); fflush(stdout);
    }
}

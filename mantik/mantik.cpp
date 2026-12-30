// The reasoning of the assistant: a small language model reads a sentence nobody taught it, and a
// trained layer picks the command. It can only choose from the list, it cannot make anything up.
//   mantik model katman threads      writes its number and "hazir", then reads a sentence per line and answers "sure<TAB>command<TAB>words"
//   mantik model -vektor out threads writes what the model makes of every line, for the training
// It ends when its input ends, so it can never outlive the app.
#include "llama.h"
#include "ortak.h"
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iostream>
#include <sys/resource.h>
#include <unistd.h>
using namespace std;
int main(int c, char ** a) {
    if (c < 4) return 1;
    // It is started while the user still speaks. Writing that down comes first.
    setpriority(PRIO_PROCESS, 0, 10);
    llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr); llama_backend_init();
    const bool vectors = !strcmp(a[2], "-vektor");
    // The app holds us by this number while it needs the processor for itself.
    if (!vectors) { printf("%d\n", getpid()); fflush(stdout); }
    const int threads = atoi(a[c - 1]);
    auto * model = llama_model_load_from_file(a[1], llama_model_default_params()); if (!model) return 2;
    auto * v = llama_model_get_vocab(model); auto cp = llama_context_default_params();
    cp.n_ctx = 512; cp.n_batch = cp.n_ubatch = 512; cp.n_seq_max = 2; cp.kv_unified = true; cp.embeddings = true;
    cp.pooling_type = LLAMA_POOLING_TYPE_NONE; cp.n_threads = cp.n_threads_batch = threads;
    auto * ctx = llama_init_from_model(model, cp); if (!ctx) return 2;
    auto * mem = llama_get_memory(ctx); const int D = llama_model_n_embd(model);
    auto tokens = [&](const string & p) { vector<llama_token> t(p.size() + 8); t.resize(max(0, llama_tokenize(v, p.data(), p.size(), t.data(), t.size(), false, true))); return t; };
    auto read = [&](const vector<llama_token> & t, int pos, int seq, V & sum, V & last) {
        llama_batch b = llama_batch_init(t.size(), 0, 1); b.n_tokens = t.size();
        for (size_t i = 0; i < t.size(); i++) { b.token[i] = t[i]; b.pos[i] = pos + i; b.n_seq_id[i] = 1; b.seq_id[i][0] = seq; b.logits[i] = 1; }
        bool ok = !llama_decode(ctx, b);
        if (ok) for (size_t i = 0; i < t.size(); i++) { float * e = llama_get_embeddings_ith(ctx, i); for (int k = 0; k < D; k++) sum[k] += e[k]; last.assign(e, e + D); }
        llama_batch_free(b); return ok;
    };
    auto head = tokens(HEAD); V base(D), x; if (!read(head, 0, 0, base, x)) return 3;
    auto look = [&](const string & s, V & mean, V & last) {
        auto t = tokens(s + TAIL); if (t.size() > 200) return false;
        llama_memory_seq_rm(mem, 1, -1, -1); llama_memory_seq_cp(mem, 0, 1, -1, -1);
        mean = base; if (!read(t, head.size(), 1, mean, last)) return false; unit(mean); unit(last); return true;
    };
    string line; V mean, last;
    if (vectors) {
        ofstream out(a[3], ios::binary); out.write((const char *) &D, 4);
        while (getline(cin, line)) { if (!look(line, mean, last)) return 4; out.write((const char *) mean.data(), D * 4); out.write((const char *) last.data(), D * 4); }
        return 0;
    }
    ifstream f(a[2], ios::binary); auto num = [&]() { int32_t n = 0; f.read((char *) &n, 4); return n; };
    auto text = [&]() { int n = num(); string s(n > 0 && n < 1000 ? n : 0, 0); f.read(&s[0], s.size()); return s; };
    if (num() != 0x314e4d50 || num() != D) return 5; const int C = num(), d = 2 * D + LETTERS; if (C < 1 || C > 2000) return 5;
    V shift(2 * D), scale(2 * D); f.read((char *) shift.data(), 8 * D); f.read((char *) scale.data(), 8 * D);
    vector<string> name(C), says(C); V step(C), bias(C); vector<vector<int8_t>> w(C, vector<int8_t>(d));
    for (int k = 0; k < C; k++) { name[k] = text(); says[k] = text(); f.read((char *) &step[k], 4); f.read((char *) &bias[k], 4); f.read((char *) w[k].data(), d); }
    if (!f) return 5;
    setpriority(PRIO_PROCESS, 0, 0);
    puts("hazir"); fflush(stdout);
    while (getline(cin, line)) {
        if (!look(line, mean, last)) { puts("0\t-\t"); fflush(stdout); continue; }
        for (int i = 0; i < D; i++) { mean[i] = (mean[i] - shift[i]) * scale[i]; last[i] = (last[i] - shift[D + i]) * scale[D + i]; }
        unit(mean); unit(last); V q = mean; q.insert(q.end(), last.begin(), last.end()); V g = letters(line); q.insert(q.end(), g.begin(), g.end());
        int best = 0; V z(C); for (int k = 0; k < C; k++) { float s = 0; for (int j = 0; j < d; j++) s += w[k][j] * q[j]; z[k] = s * step[k] + bias[k]; if (z[k] > z[best]) best = k; }
        double sum = 0; for (float r : z) sum += exp(r - z[best]);
        printf("%.3f\t%s\t%s\n", 1 / sum, name[best].c_str(), says[best].c_str()); fflush(stdout);
    }
}

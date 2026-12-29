#!/usr/bin/env python3
"""Changes the llama.cpp server so that guessing ahead rests while it loses time.
On an ARM processor a round with the helper costs about twice a plain round. In tables and tool calls
most guesses are right and it wins; in ordinary Hebrew text most are wrong and it loses."""
import sys
f = sys.argv[1] + "/tools/server/server-context.cpp"
s = open(f).read()
def sub(a, b):
    global s
    assert s.count(a) == 1, (s.count(a), a)
    s = s.replace(a, b)
sub("    std::vector<uint64_t> n_accepted_per_pos;\n\n" if "    std::vector<uint64_t> n_accepted_per_pos;\n\n" in s else "    std::vector<uint64_t> n_accepted_per_pos;\n",
    "    std::vector<uint64_t> n_accepted_per_pos;\n    // rounds and right guesses in the current window, plain rounds left, and how long the next rest is\n    int fast_rounds = 0, fast_hits = 0, fast_long = 16;\n    mutable int fast_rest = 0;\n\n")
sub("        n_accepted_per_pos.clear();\n", "        n_accepted_per_pos.clear();\n        fast_rounds = 0; fast_hits = 0; fast_long = 16; fast_rest = 0;\n")
sub("        // determine the max draft that fits the current slot state\n",
    "        if (fast_rest > 0 && spec_draft.empty()) {\n            fast_rest--;\n            return 0;\n        }\n\n        // determine the max draft that fits the current slot state\n")
sub("            slot.stats.n_draft_verif_steps += 1;\n",
    "            slot.stats.n_draft_verif_steps += 1;\n            slot.fast_hits += (int) n_accepted;\n            if (++slot.fast_rounds == 3) {\n                if (slot.fast_hits < 4) { slot.fast_rest = slot.fast_long; slot.fast_long = std::min(64, slot.fast_long * 2); } else { slot.fast_long = 16; }\n                slot.fast_rounds = 0; slot.fast_hits = 0;\n            }\n")
sub("        // determine the max draft that fits the current slot state\n", "        if (!task->params.guess) {\n            return 0;\n        }\n\n        // determine the max draft that fits the current slot state\n")
open(f, "w").write(s)
f = sys.argv[1] + "/tools/server/server-task.h"; s = open(f).read()
sub("    bool return_progress = false;\n", "    bool return_progress = false;\n    bool guess           = true; // may this request be guessed ahead\n")
open(f, "w").write(s)
f = sys.argv[1] + "/tools/server/server-schema.cpp"; s = open(f).read()
i = s.index('    add((new field_bool("cache_prompt", params.cache_prompt))'); s = s[:i] + '    add((new field_bool("guess", params.guess))\n        ->set_desc("Guess ahead in this request"));\n\n' + s[i:]
open(f, "w").write(s)
print("guessing ahead now rests when it loses")

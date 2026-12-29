import unittest

from quiz_helpers import collect_exact, final_answer


class CollectExactTests(unittest.TestCase):
    def test_fetches_partial_final_chunk(self):
        calls = []

        def fetch(count):
            calls.append(count)
            start = sum(calls[:-1])
            return list(range(start, start + count))

        result = collect_exact(fetch, 14)
        self.assertEqual(calls, [6, 6, 2])
        self.assertEqual(result, list(range(14)))

    def test_exact_multiple_and_small_count(self):
        calls = []
        result = collect_exact(lambda count: calls.append(count) or ["q"] * count, 12)
        self.assertEqual(calls, [6, 6])
        self.assertEqual(len(result), 12)
        self.assertEqual(len(collect_exact(lambda count: ["q"] * count, 3)), 3)

    def test_zero_count_does_not_fetch(self):
        self.assertEqual(collect_exact(lambda count: self.fail("unexpected fetch"), 0), [])

    def test_short_dataset_response_fails_loudly(self):
        with self.assertRaisesRegex(RuntimeError, "requested 6"):
            collect_exact(lambda count: ["short"], 8)


class FinalAnswerTests(unittest.TestCase):
    def test_reads_explicit_final_answer_after_reasoning(self):
        self.assertEqual(final_answer("A looks plausible. B is not.\nFinal answer: (D)."), "D")

    def test_reads_hebrew_label(self):
        self.assertEqual(final_answer("חשבתי על A ועל C.\nתשובה: B"), "B")

    def test_accepts_only_a_bare_terminal_choice_without_label(self):
        self.assertEqual(final_answer("Reasoning mentions A and C.\n(D)"), "D")
        self.assertEqual(final_answer("Reasoning mentions A and C. I choose D because of the evidence."), "")

    def test_does_not_guess_a_letter_from_reasoning(self):
        self.assertEqual(final_answer("A is possible, but B and C are weaker. The explanation ends here."), "")


if __name__ == "__main__":
    unittest.main()

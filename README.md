# AllQuiz

A small Android app for custom typed-answer quizzes.

- **Make a quiz** in the app: type a question and its answer, then *Save & next* for the next card. A card can have more than one accepted answer.
- **Import** from a file, a share from another app, or pasted text: one card per line, question and answer separated by a tab, comma or semicolon (`Capital of France,Paris`). Extra accepted answers go in the answer separated by `|` (`colour | color`). Anki "Notes in Plain Text" exports and `Q:` / `A:` lines also work.
- **Packs**: a line `## Quiz name` starts a new quiz, so one file can hold many quizzes; importing it from the quiz list creates them all, and can replace quizzes that have the same names.
- **Play**: questions come up at random and you type the answer (case, extra spaces and a full stop at the end don't matter; accents do). New cards and cards you get wrong come up more often; a card you just saw never comes straight back. A wrong answer resets that card's streak. Mistyped it? *I was right* counts it as correct.
- **Checklists in order**: neighbouring cards numbered `Spin · 1`, `Spin · 2`, … form a checklist. The quiz screen lists them under *In order*. New steps are added to the chain one at a time (in blocks of about five), then you do full runs. The cue is the situation and the step just done, never a number. A second line in the question (`If still burning`) is shown as a condition. By voice you can say several steps in one breath. A miss goes back two steps.
- **Timer**: on by default for quizzes whose name starts with "Red", with a switch on the quiz screen. It starts after the first clean run: 6 s to begin each answer, 20% less after every clean run, down to 2.5 s. The clock stops when you start typing or speaking. A checklist is learned after clean runs on three different days.
- **Emergency drill**: once two timed checklists have had a clean run, the main screen offers a drill that throws them at you at random.
- **Voice**: tap the mic and say the answer. The app takes up to ten guesses from the phone's speech recognition and accepts any that match, allows one wrong letter in longer words, reads spoken numbers ("two thousand" = 2000, "seventy knots" = 70) and passes the quiz's words to the recognizer as hints (Android 13+). After a right spoken answer the next question comes up and the mic listens again; a wrong one waits for *Next*. Touching the answer box goes back to typing.
- **Number pad**: when a card's main answer is a number, the number keyboard comes up.
- The quiz is over when **every card has been answered correctly 10 times in a row**. Progress is saved after every answer.
- **Export** writes a tab-separated file that this app and Anki can both import.

## Getting the app

Every push to `main` builds the APK on GitHub and publishes it as a release. Download `allquiz.apk` from the latest release on your phone and open it.

To keep updates installing over the previous version (and keep your quizzes), the builds need a permanent signing key: put the base64 of the key file in a repository secret named `SIGNING_KEYSTORE_B64`. Without it each build is signed with a temporary key, and you'd have to uninstall before installing the new version.

// The longest run of makes in a session. Sessions saved before the streak was stored have 0, so it is
// worked out from the shots.
export function longestStreak({ longestStreak: stored, shots_results: shots }) {
    let best = 0;
    let run = 0;
    for (const shot of shots ?? []) {
        run = shot === 1 ? run + 1 : 0;
        best = Math.max(best, run);
    }
    return best || stored || 0;
}

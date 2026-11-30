import { getCurrentUser } from "./auth.js";
import { API_BASE_URL, ANALYSIS_API_URL } from '../config.js';

// Sessions that could not be saved because their user was no longer signed in.
// They stay in this browser until that user signs in again.
const PENDING_KEY = 'nbn_pendingSessions';

function readPending() {
    try {
        return JSON.parse(localStorage.getItem(PENDING_KEY)) || [];
    } catch {
        return [];
    }
}

function writePending(entries) {
    localStorage.setItem(PENDING_KEY, JSON.stringify(entries));
}

function keepForLater(payload) {
    writePending([...readPending(), { key: `${Date.now()}-${Math.random()}`, payload }]);
}

function isSignedInAs(userId) {
    const user = getCurrentUser();
    return user?.userId === userId && user.expires > new Date();
}

function postSession(payload) {
    const headers = { "Content-Type": "application/json" };
    if (payload.userId) {
        headers.Authorization = `Bearer ${localStorage.getItem('authToken')}`;
    }
    return fetch(`${API_BASE_URL}/api/session`, {
        method: "POST",
        headers,
        body: JSON.stringify(payload),
    });
}

const needsSignIn = (response) => response.status === 401 || response.status === 403;

// startedBy is the user who started the analysis. It can outlast their sign-in.
// Resolves to 'saved', 'failed', or 'sign-in' when the session is kept until they sign in again.
export async function sendSessionData(sessionData, startedBy) {
    try {
        const owner = startedBy ?? getCurrentUser();

        const payload = {
            // Guests send none. The API does not take null for an id.
            userId: owner?.userId,
            makes: sessionData.makes,
            misses: sessionData.misses,
            longest_streak: sessionData.longest_streak,
            average_angle: sessionData.average_angle,
            average_make_angle: sessionData.average_make_angle,
            average_miss_angle: sessionData.average_miss_angle,
            fg_percentage: sessionData.fg_percentage,
            shot_angles: sessionData.shot_angles,
            shots_results: sessionData.shots_results,
            total_shots: sessionData.total_shots
        };

        if (owner && !isSignedInAs(owner.userId)) {
            keepForLater(payload);
            return 'sign-in';
        }

        const response = await postSession(payload);

        if (owner && needsSignIn(response)) {
            keepForLater(payload);
            return 'sign-in';
        }

        const result = await response.json();
        if (response.ok) {
            console.log("Session saved successfully:", result);
            return 'saved';
        }
        console.error("Failed to save session:", result.error);
    } catch (error) {
        console.error("Error saving session:", error);
    }
    return 'failed';
}

async function sendPending() {
    const user = getCurrentUser();
    if (!user || !isSignedInAs(user.userId)) return;

    for (const { key, payload } of readPending()) {
        if (payload.userId !== user.userId) continue;
        try {
            const response = await postSession(payload);
            if (needsSignIn(response) || response.status >= 500) return;
            if (!response.ok) console.error("Dropped a kept session the server does not accept:", response.status);
            writePending(readPending().filter((entry) => entry.key !== key));
        } catch (error) {
            console.error("Error saving a kept session:", error);
            return;
        }
    }
}

let sendingPending = null;

// Saves what was kept for the signed-in user. Calls made while it runs share the same run.
export function sendPendingSessions() {
    sendingPending ??= sendPending().finally(() => { sendingPending = null; });
    return sendingPending;
}

export async function getVideoDuration(file) {
    return new Promise((resolve, reject) => {
        const video = document.createElement('video');
        video.preload = 'metadata';
        video.onloadedmetadata = () => {
            window.URL.revokeObjectURL(video.src);
            resolve(video.duration);
        };
        video.onerror = () => {
            reject("Could not load video metadata.");
        };
        video.src = URL.createObjectURL(file);
    });
}

// NOTE: sendVideoForAnalysis is deprecated in favor of AnalysisContext.jsx
// Keeping only the duration logic helper if needed elsewhere.
export async function sendVideoForAnalysis(file, hoopLeft, hoopRight, navigate) {
    // This function is being phased out.
    // Use AnalysisContext.startAnalysis for production use.
    console.warn("sendVideoForAnalysis is deprecated. Use AnalysisContext instead.");
}
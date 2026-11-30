import React, { createContext, useState, useContext } from 'react';
import { ANALYSIS_API_URL } from '../config';
import { sendSessionData, getVideoDuration } from '../js/videoProcessing';
import { getCurrentUser } from '../js/auth';
import AnalysisCompletePopup from '../components/AnalysisCompletePopup';
import AnalysisProcessingPopup from '../components/AnalysisProcessingPopup';
import LimitExceededModal from '../components/LimitExceededModal';
import SignInToSavePopup from '../components/SignInToSavePopup';
import { useNavigate, useLocation } from 'react-router-dom';
import axios from 'axios';
import useEntitlements from '../hooks/useEntitlements';

const AnalysisContext = createContext({
    status: 'idle',
    result: null,
    error: null,
    uploadProgress: 0,
    startAnalysis: () => Promise.resolve()
});

export const useAnalysis = () => {
    const context = useContext(AnalysisContext);
    if (context === undefined) {
        console.error("useAnalysis must be used within an AnalysisProvider");
    }
    return context;
};

export const AnalysisProvider = ({ children }) => {
    const [status, setStatus] = useState('idle'); // idle, processing, completed, failed
    const [result, setResult] = useState(null);
    const [error, setError] = useState(null);
    const [showProcessingPopup, setShowProcessingPopup] = useState(false);
    const [showCompletePopup, setShowCompletePopup] = useState(false);
    const [showLimitModal, setShowLimitModal] = useState(false);
    const [showSignInPopup, setShowSignInPopup] = useState(false);
    const [limitDetails, setLimitDetails] = useState({ planName: '', maxDuration: 0, actualDuration: 0, isGuest: true });
    const [uploadProgress, setUploadProgress] = useState(0);
    const { limits, usage, refresh: refreshEntitlements } = useEntitlements();
    const location = useLocation();
    const navigate = useNavigate();

    const startAnalysis = async (videoFile, hoopLeft, hoopRight, showAngle) => {
        const startedBy = getCurrentUser();

        // Enforce Count Limit
        if (usage.remaining <= 0) {
            setLimitDetails({ 
                reason: 'count',
                planName: limits.planName || usage.plan, 
                maxCount: usage.plan === 'guest' ? limits.dailyCount : limits.weeklyCount,
                isGuest: usage.plan === 'guest'
            });
            setShowLimitModal(true);
            return;
        }

        try {
            const duration = await getVideoDuration(videoFile);
            if (duration > limits.maxDuration) {
                setLimitDetails({ 
                    reason: 'duration',
                    planName: limits.planName || usage.plan, 
                    maxDuration: limits.maxDuration, 
                    actualDuration: duration, 
                    isGuest: usage.plan === 'guest' 
                });
                setShowLimitModal(true);
                return;
            }
        } catch (err) {
            console.error("Duration check failed:", err);
            setError("Could not verify video duration.");
            return;
        }

        setStatus('processing');
        setShowProcessingPopup(true);
        setError(null);
        setResult(null);
        setUploadProgress(0);
        setShowSignInPopup(false);

        try {
            const formData = new FormData();
            formData.append("video", videoFile);
            formData.append("hoopLeft", JSON.stringify(hoopLeft));
            formData.append("hoopRight", JSON.stringify(hoopRight));
            formData.append("showAngle", showAngle);

            // Using the synchronous endpoint defined in server.py
            const response = await axios.post(`${ANALYSIS_API_URL}/upload-and-analyze`, formData, {
                onUploadProgress: (progressEvent) => {
                    const percentCompleted = Math.round((progressEvent.loaded * 100) / progressEvent.total);
                    setUploadProgress(percentCompleted);
                }
            });

            const data = response.data;

            if (data.success) {
                setResult(data.data);
                setStatus('completed');
                
                // Only show the complete popup if the user is not already on the results page
                if (location.pathname !== '/results') {
                    setShowCompletePopup(true);
                }

                // Save to session storage as before (for compatibility if needed)
                sessionStorage.setItem("analysisResults", JSON.stringify(data.data));

                // Send session data
                const saved = await sendSessionData(data.data, startedBy);
                if (saved === 'sign-in') setShowSignInPopup(true);

                // Refresh entitlements after successful analysis
                refreshEntitlements();
            } else {
                setStatus('failed');
                setError(data.error || 'Upload failed');
            }
        } catch (err) {
            setStatus('failed');
            const errorMsg = err.response?.data?.error || err.message || 'Upload failed';
            setError(errorMsg);
        }
    };

    const handleDismissComplete = () => {
        setStatus('idle');
        setResult(null);
        setShowCompletePopup(false);
    };

    const handleDismissProcessing = () => {
        setShowProcessingPopup(false);
    };

    const handleViewResults = () => {
        handleDismissComplete();
        navigate('/results');
    };

    const handleSignIn = () => {
        setShowCompletePopup(false);
        setShowProcessingPopup(false);
        setShowSignInPopup(false);
        navigate('/login');
    };

    return (
        <AnalysisContext.Provider value={{ startAnalysis, status, error, result, uploadProgress }}>
            {children}
            {showProcessingPopup && (
                <AnalysisProcessingPopup
                    onDismiss={handleDismissProcessing}
                    progress={uploadProgress}
                />
            )}
            {showCompletePopup && status === 'completed' && (
                <AnalysisCompletePopup
                    onDismiss={handleDismissComplete}
                    onViewResults={handleViewResults}
                />
            )}
            {showSignInPopup && (
                <SignInToSavePopup
                    onDismiss={() => setShowSignInPopup(false)}
                    onSignIn={handleSignIn}
                />
            )}
            {showLimitModal && (
                <LimitExceededModal
                    onClose={() => setShowLimitModal(false)}
                    {...limitDetails}
                />
            )}
        </AnalysisContext.Provider>
    );
};

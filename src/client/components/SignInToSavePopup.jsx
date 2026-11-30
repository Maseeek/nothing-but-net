import React from 'react';
import '../css/MainPage.css';

const SignInToSavePopup = ({ onDismiss, onSignIn }) => {
    return (
        <div className="popup-overlay">
            <div className="popup-content glass sign-in-popup">
                <h2>Sign in to save this session</h2>
                <p>
                    You are no longer signed in, so this session is not in your history yet.
                    Sign in again in this browser and it will be saved.
                </p>
                <div className="sign-in-popup-actions">
                    <button className="btn-secondary" onClick={onDismiss}>Not now</button>
                    <button className="btn-primary" onClick={onSignIn}>Sign in</button>
                </div>
            </div>
        </div>
    );
};

export default SignInToSavePopup;

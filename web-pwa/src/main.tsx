import React from 'react';
import ReactDOM from 'react-dom/client';
import { AermProvider } from './context/AermContext';
import App from './App';
import './index.css';

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <AermProvider>
      <App />
    </AermProvider>
  </React.StrictMode>
);

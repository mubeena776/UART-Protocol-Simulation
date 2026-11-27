import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import './style.css';

const show = (msg: string) => {
  document.body.insertAdjacentHTML('afterbegin',
    '<pre style="color:#b00;background:#fff;padding:16px;white-space:pre-wrap;position:relative;z-index:99999">' +
    String(msg).replace(/</g, '&lt;') + '</pre>');
};
window.addEventListener('error', e => show('ERROR: ' + e.message + '\n' + (e.error?.stack || '')));
window.addEventListener('unhandledrejection', e => show('PROMISE ERROR: ' + e.reason));

class Boundary extends React.Component<{ children: React.ReactNode }, { err: string }> {
  state = { err: '' };
  static getDerivedStateFromError(e: Error) { return { err: e.stack || e.message }; }
  render() { return this.state.err ? <pre style={{ color: '#b00', whiteSpace: 'pre-wrap', padding: 16 }}>{this.state.err}</pre> : this.props.children; }
}

createRoot(document.getElementById('root')!).render(<Boundary><App /></Boundary>);
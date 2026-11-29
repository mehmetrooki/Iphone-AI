// Tüm veriler yalnızca bu telefonda (tarayıcı deposunda) tutulur; hiçbir sunucuya gönderilmez.
import { emptyProfile } from './profile.js';

const KEY = 'sesli-asistan.v1';

export function defaultState() {
  return {
    contacts: [],
    customApps: [],
    commands: [],
    profile: emptyProfile(),
    trainingIndex: 0,
    settings: { confirmAlways: false, tts: true, handsFree: false, countryCode: '90', smsShortcut: '',
      ai: true, geminiKey: '', geminiModel: '',
      wake: false, wakeWord: 'Loki' },
  };
}

export function loadState() {
  const base = defaultState();
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) || 'null');
    if (!saved) return base;
    return { ...base, ...saved, settings: { ...base.settings, ...(saved.settings || {}) }, profile: { ...base.profile, ...(saved.profile || {}) } };
  } catch {
    return base;
  }
}

export function saveState(state) {
  try {
    localStorage.setItem(KEY, JSON.stringify(state));
    return true;
  } catch {
    return false;
  }
}

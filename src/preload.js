'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('api', {
  getState: () => ipcRenderer.invoke('app:get-state'),
  refresh: () => ipcRenderer.invoke('app:refresh'),
  showMenu: () => ipcRenderer.invoke('app:show-menu'),
  openSettings: () => ipcRenderer.invoke('app:open-settings'),
  openLogs: () => ipcRenderer.invoke('app:open-logs'),

  dragStart: (x, y) => ipcRenderer.send('app:drag-start', { x, y }),
  dragMove: (x, y) => ipcRenderer.send('app:drag-move', { x, y }),
  dragEnd: () => ipcRenderer.send('app:drag-end'),

  updateSettings: (patch) => ipcRenderer.invoke('settings:update', patch),
  searchCity: (q) => ipcRenderer.invoke('settings:search-city', q),
  setLocation: (loc) => ipcRenderer.invoke('settings:set-location', loc),
  useIpLocation: () => ipcRenderer.invoke('settings:use-ip'),

  onState: (cb) => {
    const handler = (_e, data) => cb(data);
    ipcRenderer.on('state', handler);
    return () => ipcRenderer.removeListener('state', handler);
  }
});

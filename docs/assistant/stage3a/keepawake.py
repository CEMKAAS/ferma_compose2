"""Scoped Windows system-awake lease while explicitly listed benchmark processes live."""
import ctypes
from ctypes import wintypes
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import time

ROOT=Path(__file__).resolve().parent
def main():
    kernel=ctypes.WinDLL('kernel32',use_last_error=True)
    kernel.OpenProcess.argtypes=[wintypes.DWORD,wintypes.BOOL,wintypes.DWORD]
    kernel.OpenProcess.restype=wintypes.HANDLE
    kernel.WaitForSingleObject.argtypes=[wintypes.HANDLE,wintypes.DWORD]
    kernel.WaitForSingleObject.restype=wintypes.DWORD
    kernel.CloseHandle.argtypes=[wintypes.HANDLE]
    kernel.SetThreadExecutionState.argtypes=[wintypes.DWORD]
    kernel.SetThreadExecutionState.restype=wintypes.DWORD
    handles={};seen=set();deadline=time.monotonic()+26*3600
    report=dict(pid=os.getpid(),started_utc=datetime.now(timezone.utc).isoformat(),state='starting',
                method='SetThreadExecutionState ES_CONTINUOUS|ES_SYSTEM_REQUIRED; scoped to this thread',
                global_power_plan_changed=False,max_hours=26)
    def save():
        (ROOT/'keepawake-status.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf8')
    try:
        while time.monotonic()<deadline:
            pids=json.loads((ROOT/'keepawake-pids.json').read_text())
            for pid in pids:
                if type(pid) is not int or pid<=0:raise ValueError('Invalid process ID')
                if pid not in seen:
                    seen.add(pid)
                    handle=kernel.OpenProcess(0x00100000,False,pid)  # SYNCHRONIZE only
                    if handle:handles[pid]=handle
            active=[pid for pid,h in handles.items() if kernel.WaitForSingleObject(h,0)==258]
            report.update(active_pids=active,state='active' if active else 'released')
            save()
            if not active:break
            if not kernel.SetThreadExecutionState(0x80000001):raise ctypes.WinError(ctypes.get_last_error())
            time.sleep(30)
    finally:
        kernel.SetThreadExecutionState(0x80000000)
        for handle in handles.values():kernel.CloseHandle(handle)
        report.update(state='released',ended_utc=datetime.now(timezone.utc).isoformat());save()

if __name__=='__main__':main()

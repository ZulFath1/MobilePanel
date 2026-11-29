use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct BatteryInfo {
    pub percent: u8,
    pub plugged_in: bool,
    pub charging: bool,
    pub remaining_mins: Option<u32>,
}

pub fn read_battery() -> Option<BatteryInfo> {
    #[cfg(windows)]
    {
        win::read_battery()
    }
    #[cfg(not(windows))]
    {
        None
    }
}

#[cfg(windows)]
mod win {
    use super::BatteryInfo;
    use windows_sys::Win32::System::Power::{GetSystemPowerStatus, SYSTEM_POWER_STATUS};

    pub fn read_battery() -> Option<BatteryInfo> {
        let mut st: SYSTEM_POWER_STATUS = unsafe { std::mem::zeroed() };
        let ok = unsafe { GetSystemPowerStatus(&mut st) };
        if ok == 0 {
            return None;
        }
        // 128 = No system battery (desktop PC), 255 = Unknown
        if (st.BatteryFlag & 128) != 0 || st.BatteryLifePercent == 255 {
            return None;
        }
        let percent = st.BatteryLifePercent.min(100);
        let plugged_in = st.ACLineStatus == 1;
        let charging = (st.BatteryFlag & 8) != 0;
        let remaining_mins = if st.BatteryLifeTime != u32::MAX && st.BatteryLifeTime > 0 {
            Some(st.BatteryLifeTime / 60)
        } else {
            None
        };
        Some(BatteryInfo {
            percent,
            plugged_in,
            charging,
            remaining_mins,
        })
    }
}

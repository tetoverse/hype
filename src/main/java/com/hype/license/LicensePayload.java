package com.hype.license;

public class LicensePayload {
    public String code;
    public String hwid;
    public String plan;
    public boolean isTrial;
    public long issuedAt;
    public long activatedAt;
    public long verifiedUntil;
    public Long expiresAt;
    public int maxDevices = 1;
    public int usedDevices = 1;
    public boolean isAdmin;
}

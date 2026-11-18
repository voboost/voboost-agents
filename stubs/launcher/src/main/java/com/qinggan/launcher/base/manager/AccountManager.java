package com.qinggan.launcher.base.manager;

import android.content.SharedPreferences;
import com.qinggan.account.AccountInfoBean;

/** Account-scoped preference seam matching the observed OEM static API. */
public final class AccountManager {
    private static SharedPreferences preferences;
    private static AccountInfoBean accountInfo = new AccountInfoBean("guest");

    private AccountManager() {}

    public static SharedPreferences getAccountSharedPreferences() {
        return preferences;
    }

    public static AccountInfoBean getAccountInfo() {
        return accountInfo;
    }

    public static String getAccountId(AccountInfoBean info) {
        return info == null || info.getAccountId() == null ? "guest" : info.getAccountId();
    }

    public static void updateAccount(String accountId) {
        accountInfo = new AccountInfoBean(accountId == null ? "guest" : accountId);
    }

    public static void reLoad() {
        if (accountInfo == null) accountInfo = new AccountInfoBean("guest");
    }

    public static void setAccountSharedPreferences(SharedPreferences value) {
        preferences = value;
    }
}

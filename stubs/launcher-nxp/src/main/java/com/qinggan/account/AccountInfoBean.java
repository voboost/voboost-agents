package com.qinggan.account;

/** Semantic account identity used by the exact launcher account API. */
public final class AccountInfoBean {
    private final String accountId;

    public AccountInfoBean(String accountId) {
        this.accountId = accountId;
    }

    public String getAccountId() {
        return accountId;
    }
}

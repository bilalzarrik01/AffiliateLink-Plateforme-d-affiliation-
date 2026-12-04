package com.affiliatelink.security.authentication;

import com.affiliatelink.security.authorization.Role;

record LoginResult(Long profileId, Role role) {
}

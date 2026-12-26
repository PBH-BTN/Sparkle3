package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.security.SocialIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.naming.Context;
import javax.naming.directory.SearchControls;
import javax.naming.ldap.InitialLdapContext;
import javax.naming.ldap.StartTlsRequest;
import javax.naming.ldap.StartTlsResponse;
import java.util.Base64;
import java.util.Hashtable;

import static com.ghostchu.btn.sparkle.service.SocialCatalog.invalid;

@Service
@RequiredArgsConstructor
public class SocialDirectory {
    private final SocialCatalog catalog;

    public SocialIdentity authenticate(SocialCatalog.Version version, String username, String password) throws Exception {
        if (username == null || username.isBlank() || username.length() > 255
                || password == null || password.isEmpty() || password.length() > 4096) throw invalid();
        var c = version.settings();
        var endpoint = SocialCatalog.endpoint(c.get("authorization"), true);
        var env = new Hashtable<String,String>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.PROVIDER_URL, endpoint.toString());
        env.put(Context.REFERRAL,"throw");
        env.put("com.sun.jndi.ldap.connect.timeout","4000");
        env.put("com.sun.jndi.ldap.read.timeout","5000");
        env.put("java.naming.ldap.attributes.binary","objectGUID");
        var context = new InitialLdapContext(env,null);
        StartTlsResponse tls = null;
        try {
            if ("ldap".equals(endpoint.getScheme())) {
                tls = (StartTlsResponse) context.extendedOperation(new StartTlsRequest());
                tls.negotiate();
            }
            String bind = c.getOrDefault("bind","");
            if (!bind.isBlank()) bind(context, bind, catalog.secret(version));
            String filter = c.get("filter");
            if (filter == null || !filter.contains("{0}")) throw invalid();
            var controls = new SearchControls(SearchControls.SUBTREE_SCOPE,2,5000,
                    new String[]{c.get("subject"),"memberOf"},false,false);
            var result = context.search(c.get("base"),filter,new Object[]{username},controls);
            String dn;
            String subject;
            try {
                var row = result.next();
                if (result.hasMore() || !row.isRelative()) throw invalid();
                dn = row.getNameInNamespace();
                var attributes = row.getAttributes();
                var id = attributes.get(c.get("subject"));
                if (id == null || id.size() != 1) throw invalid();
                subject = id.get() instanceof byte[] bytes ? Base64.getEncoder().encodeToString(bytes) : id.get().toString();
                String group = c.getOrDefault("group","");
                if (!group.isBlank() && (attributes.get("memberOf") == null || !attributes.get("memberOf").contains(group))) {
                    throw invalid();
                }
            } finally { result.close(); }
            bind(context,dn,password);
            return new SocialIdentity(version.key(),null,subject);
        } finally {
            try { if (tls != null) tls.close(); } finally { context.close(); }
        }
    }

    private static void bind(InitialLdapContext context, String dn, String password) throws Exception {
        if (dn.isBlank() || password.isEmpty()) throw invalid();
        context.addToEnvironment(Context.SECURITY_AUTHENTICATION,"simple");
        context.addToEnvironment(Context.SECURITY_PRINCIPAL,dn);
        context.addToEnvironment(Context.SECURITY_CREDENTIALS,password);
        context.reconnect(null);
    }
}

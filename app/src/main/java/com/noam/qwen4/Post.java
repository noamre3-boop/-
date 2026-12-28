package com.noam.qwen4;

import org.json.*;
import java.util.*;
import javax.mail.*;
import javax.mail.internet.*;
import javax.mail.search.*;

/** The user's mailbox, straight from the phone to the mail provider (IMAP and SMTP over TLS). */
final class Post {
    static final String[][] HOSTS = { // address ending, reading, sending
        {"gmail.com", "imap.gmail.com", "smtp.gmail.com"}, {"googlemail.com", "imap.gmail.com", "smtp.gmail.com"},
        {"yahoo.com", "imap.mail.yahoo.com", "smtp.mail.yahoo.com"}, {"icloud.com", "imap.mail.me.com", "smtp.mail.me.com"}, {"walla.co.il", "imap.walla.co.il", "smtp.walla.co.il"}};

    static JSONObject conf() { try { return new JSONObject(Core.pref("mail", "{}")); } catch (JSONException e) { return new JSONObject(); } }
    static boolean on() { return conf().has("user"); }
    static String[] hosts(String user) {
        String d = user.substring(user.indexOf('@') + 1).toLowerCase();
        for (String[] h : HOSTS) if (h[0].equals(d)) return new String[]{h[1], h[2]};
        return new String[]{"imap." + d, "smtp." + d};
    }

    static Store open(String user, String pass, String host) throws Exception {
        Properties p = new Properties();
        p.put("mail.store.protocol", "imaps");
        p.put("mail.imaps.connectiontimeout", "15000"); p.put("mail.imaps.timeout", "25000");
        p.put("mail.imaps.ssl.checkserveridentity", "true");
        p.put("mail.imaps.partialfetch", "true");
        Store s = Session.getInstance(p).getStore("imaps");
        s.connect(host, 993, user, pass);
        return s;
    }
    static void connect(String user, String pass, boolean send) throws Exception {
        user = user.trim();
        pass = pass.replaceAll("\\s", ""); // app passwords are shown in groups of four
        if (!user.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw new Exception("כתובת המייל לא תקינה");
        String[] h = hosts(user);
        try { open(user, pass, h[0]).close(); }
        catch (AuthenticationFailedException e) { throw new Exception("המייל דחה את הסיסמה. צריך סיסמת אפליקציה, לא את הסיסמה הרגילה."); }
        catch (MessagingException e) { throw new Exception("אין חיבור לשרת המייל " + h[0]); }
        Core.setPref("mail", new JSONObject().put("user", user).put("pass", Vault.lock(pass)).put("imap", h[0]).put("smtp", h[1]).put("send", send).toString());
        Core.changed();
    }

    static String text(Part p, int depth) throws Exception {
        if (depth > 6 || Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition())) return "";
        if (p.isMimeType("text/plain")) return String.valueOf(p.getContent());
        if (p.isMimeType("text/html")) return Web.text(String.valueOf(p.getContent()));
        if (p.isMimeType("multipart/*")) {
            Multipart m = (Multipart) p.getContent();
            String best = "";
            for (int i = 0; i < m.getCount(); i++) {
                String t = text(m.getBodyPart(i), depth + 1);
                if (t.trim().isEmpty()) continue;
                if (p.isMimeType("multipart/alternative")) { if (m.getBodyPart(i).isMimeType("text/plain")) return t; best = t; }
                else best += t + "\n";
            }
            return best;
        }
        return "";
    }
    /** Unread mail as lines that start with [id], newest first. */
    static List<String> unread() throws Exception {
        List<String> out = new ArrayList<>();
        for (String l : run(new JSONObject().put("action", "unread")).split("\n")) if (l.startsWith("[")) out.add(l);
        return out;
    }
    static String who(Address[] a) { return a == null || a.length == 0 ? "" : a[0] instanceof InternetAddress ? (((InternetAddress) a[0]).getPersonal() == null ? "" : ((InternetAddress) a[0]).getPersonal() + " ") + "<" + ((InternetAddress) a[0]).getAddress() + ">" : a[0].toString(); }

    static String run(JSONObject a) throws Exception {
        if (!on() && Hub.has("gmail")) return Hub.mail(a);
        JSONObject c = conf();
        if (!c.has("user")) throw new Exception("no mailbox is connected. Tell the user to connect it in the app: חיבורים.");
        String user = c.getString("user"), pass = Vault.open(c.getString("pass")), act = a.optString("action");
        if (act.equals("send")) {
            if (!c.optBoolean("send")) throw new Exception("the user allowed reading only. They can change it in the app: חיבורים.");
            Properties p = new Properties();
            p.put("mail.smtp.host", c.getString("smtp")); p.put("mail.smtp.port", "465"); p.put("mail.smtp.auth", "true");
            p.put("mail.smtp.ssl.enable", "true"); p.put("mail.smtp.ssl.checkserveridentity", "true");
            p.put("mail.smtp.connectiontimeout", "15000"); p.put("mail.smtp.timeout", "30000");
            MimeMessage m = new MimeMessage(Session.getInstance(p));
            m.setFrom(new InternetAddress(user));
            m.setRecipients(Message.RecipientType.TO, InternetAddress.parse(a.getString("to"), true));
            m.setSubject(a.optString("subject"), "UTF-8");
            m.setText(a.getString("text"), "UTF-8");
            m.setSentDate(new Date());
            Transport t = Session.getInstance(p).getTransport("smtp");
            try { t.connect(user, pass); t.sendMessage(m, m.getAllRecipients()); } finally { t.close(); }
            return "Email sent to " + a.getString("to") + ".";
        }
        Store s = open(user, pass, c.getString("imap"));
        try {
            Folder f = s.getFolder("INBOX");
            f.open(Folder.READ_ONLY); // reading never marks a mail as read
            if (act.equals("read")) {
                Message m = ((UIDFolder) f).getMessageByUID(Long.parseLong(a.optString("id").replaceAll("\\D", "")));
                if (m == null) throw new Exception("no mail with this id");
                return "From: " + who(m.getFrom()) + "\nDate: " + PhoneTools.fmt(m.getReceivedDate().getTime()) + "\nSubject: " + m.getSubject() + "\n\n" + Web.cut(text(m, 0).replaceAll("[ \\t]+", " ").replaceAll("\\s*\\n\\s*\\n\\s*", "\n\n").trim(), 4500);
            }
            int n = f.getMessageCount();
            Message[] l;
            String q = a.optString("query").trim();
            if (!q.isEmpty()) l = f.search(new OrTerm(new SearchTerm[]{new SubjectTerm(q), new FromStringTerm(q), new BodyTerm(q)}));
            else if (act.equals("unread")) l = f.search(new FlagTerm(new Flags(Flags.Flag.SEEN), false));
            else l = n == 0 ? new Message[0] : f.getMessages(Math.max(1, n - 11), n);
            if (l.length > 12) l = Arrays.copyOfRange(l, l.length - 12, l.length);
            FetchProfile fp = new FetchProfile();
            fp.add(FetchProfile.Item.ENVELOPE); fp.add(FetchProfile.Item.FLAGS); fp.add(UIDFolder.FetchProfileItem.UID);
            f.fetch(l, fp);
            StringBuilder b = new StringBuilder();
            for (int i = l.length - 1; i >= 0; i--) b.append("[").append(((UIDFolder) f).getUID(l[i])).append("] ").append(PhoneTools.fmt(l[i].getReceivedDate().getTime())).append(' ').append(Web.cut(who(l[i].getFrom()), 60)).append(": ").append(Web.cut(String.valueOf(l[i].getSubject()), 110)).append(l[i].isSet(Flags.Flag.SEEN) ? "" : " (unread)").append('\n');
            return b.length() == 0 ? "No mail found." : b.toString();
        } finally { s.close(); }
    }
}

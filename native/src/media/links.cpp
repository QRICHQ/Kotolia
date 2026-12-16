#include "bridge/command.hpp"
#include <regex>
#include <sstream>

namespace kt {
bool valid_path(const string &s) {
    return !s.empty() && s[0] != '/' && s.find("..") == string::npos && s.find('\\') == string::npos &&
           s.find('\0') == string::npos;
}
bool web(const string &s) {
    return s.rfind("https://", 0) == 0 || s.rfind("http://", 0) == 0;
}
// Signed URLs are usable for the current process only. Never write credentials
// into library, history or download rows. Keep ordinary video identity parameters.
static std::mutex linkLock;
static std::map<string, string> links;
void rememberLink(const string &key, const string &link) {
    std::lock_guard lock(linkLock);
    if (link.empty())
        links.erase(key);
    else {
        if (links.size() >= 128)
            links.erase(links.begin());
        links[key] = link;
    }
}
void restoreLinks(J &items, const string &prefix) {
    std::lock_guard lock(linkLock);
    for (auto &row : items) {
        auto found = links.find(prefix + str(row, "id"));
        if (found != links.end())
            row["url"] = found->second;
    }
}
string stableUrl(const string &url) {
    if (!web(url))
        return url;
    auto base = url.substr(0, url.find_first_of("?#"));
    auto host = base.substr(base.find("://") + 3);
    require(!host.empty() && host.substr(0, host.find('/')).find('@') == string::npos,
            "Use a URL without a username or password.");
    if (base.size() == url.size() || url[base.size()] != '?')
        return base;
    static const std::regex secret(
        "token|auth|credential|secret|password|session|cookie|signature|(^|[-_])(sig|key|jwt|policy|expires?|"
        "expiry|exp|hdnea|hdnts|hmac|acl)($|[-_])|^x-(amz|goog|ms)-",
        std::regex::icase);
    auto query = url.substr(base.size() + 1);
    std::istringstream parts(query.substr(0, query.find('#')));
    bool first = true;
    string part;
    while (std::getline(parts, part, '&')) {
        auto key = part.substr(0, part.find('='));
        if (key.empty() || key.size() > 128 || key.find('%') != string::npos ||
            std::regex_search(key, secret))
            continue;
        base += (first ? "?" : "&") + part;
        first = false;
    }
    return base;
}
} // namespace kt

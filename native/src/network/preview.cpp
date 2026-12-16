// Loopback-only, one short-lived capability per download. No remote fetching,
// path traversal or arbitrary file serving: only the active plan is addressable.
#include "core.hpp"
#include <arpa/inet.h>
#include <fcntl.h>
#include <poll.h>
#include <strings.h>
#include <cctype>
#include <sys/socket.h>
#include <unistd.h>
#include <algorithm>
#include <condition_variable>
#include <fstream>
#include <iomanip>
#include <sstream>
#include <thread>
#include <unordered_map>

namespace kt {
namespace {
constexpr int block = 1024 * 1024;
struct Socket {
    int fd = -1;
    ~Socket() {
        if (fd >= 0)
            close(fd);
    }
    bool sendAll(const void *data, size_t size) {
        auto p = static_cast<const uint8_t *>(data);
        while (size) {
#ifdef MSG_NOSIGNAL
            auto n = send(fd, p, size, MSG_NOSIGNAL);
#else
            auto n = send(fd, p, size, 0);
#endif
            if (n <= 0)
                return false;
            p += n;
            size -= n;
        }
        return true;
    }
};

struct Preview {
    string base, token, route, fileType, identity;
    Socket listener, direct;
    J plan;
    std::unordered_map<string, string> lists;
    std::vector<std::thread> workers;
    std::mutex lock;
    std::condition_variable changed;
    std::atomic<bool> stopped{false};
    std::vector<bool> ready;
    std::vector<int> demand;
    std::vector<string> keys;
    size_t cursor = 0;
    int outstanding = -1;
    int64_t length = 0;
    int64_t cached = 0;

    // A seek can leave holes. Only reuse blocks acknowledged by advance(), and
    // only if the server still identifies the same representation.
    void checkpoint() {
        if (identity.empty() || cached == length || !cached)
            return;
        std::ofstream out(base + ".ranges", std::ios::trunc);
        out << identity << '\n';
        for (bool complete : ready)
            out << (complete ? '1' : '0');
    }

    ~Preview() {
        {
            std::lock_guard guard(lock);
            stopped = true;
        }
        changed.notify_all();
        for (auto &thread : workers)
            if (thread.joinable())
                thread.join();
    }
    string segment(int i) const {
        return base + (plan.value("nested", false) ? ".parts/" : ".") + std::to_string(i);
    }
    void playlist(const string &name, int from, int to, bool fragmented) {
        int longest = 1;
        std::ostringstream body;
        for (int i = from; i < to; ++i) {
            const auto &part = plan.at("parts")[i];
            if (!part.contains("sequence")) {
                body << "#EXT-X-MAP:URI=\"p" << i << ".mp4\"\n";
                continue;
            }
            if (part.value("boundary", false))
                body << "#EXT-X-DISCONTINUITY\n";
            int ms = part.at("duration");
            require(ms > 0 && ms <= 86400000, "Invalid segment duration");
            longest = std::max(longest, (ms + 999) / 1000);
            body << "#EXTINF:" << std::fixed << std::setprecision(3) << ms / 1000.0 << ",\np" << i
                 << (fragmented ? ".m4s" : ".ts") << "\n";
        }
        lists[name] = "#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-TARGETDURATION:" +
                      std::to_string(longest) + "\n" + body.str() + "#EXT-X-ENDLIST\n";
    }
    string start(const string &root, const J &q) {
        auto id = str(q, "id");
        token = str(q, "token");
        for (auto &value : {id, token})
            require(value.size() == 36 && value.find_first_not_of("0123456789abcdefABCDEF-") == string::npos,
                    "Invalid download session");
        base = root + "/incoming/" + id;
        route = "/" + token + "/";
        length = q.value("length", 0LL);
        string resource = "index.m3u8";
        if (length) {
            require(length > 0 && length <= 128LL * 1024 * block, "Unexpected video size");
            auto ext = str(q, "ext");
            require(ext == "mp4" || ext == "m4v" || ext == "mov" || ext == "mkv" || ext == "webm",
                    "Unsupported format");
            fileType = ext == "webm"  ? "video/webm"
                       : ext == "mkv" ? "video/x-matroska"
                       : ext == "mov" ? "video/quicktime"
                                      : "video/mp4";
            resource = "video." + ext;
            direct.fd = open(base.c_str(), O_RDWR | O_CREAT, 0600);
            require(direct.fd >= 0, "Unable to create download file");
            ready.resize((length + block - 1) / block);
            auto validator = str(q, "validator");
            if (!validator.empty() && !str(q, "source").empty()) {
                identity = hash_text(J::array({str(q, "source"), length, validator}).dump());
                std::ifstream in(base + ".ranges");
                string key, flags;
                auto size = lseek(direct.fd, 0, SEEK_END);
                if (in >> key >> flags && key == identity && flags.size() == ready.size() && size <= length) {
                    for (size_t i = 0; i < flags.size(); ++i) {
                        auto end = std::min(length, int64_t(i + 1) * block);
                        if (flags[i] == '1' && end <= size) {
                            ready[i] = true;
                            cached += end - int64_t(i) * block;
                        }
                    }
                }
            }
            unlink((base + ".ranges").c_str());
            if (!cached)
                require(ftruncate(direct.fd, 0) == 0, "Unable to reset download file");
        } else {
            plan = q.at("plan");
            auto count = int(plan.at("parts").size()), split = plan.value("split", count);
            require(count > 0 && count <= 40000 && split > 0 && split <= count, "Invalid playlist");
            ready.resize(count);
            keys.resize(count);
            playlist(split < count ? "video.m3u8" : resource, 0, split, plan.value("fragmented", false));
            if (split < count) {
                playlist("audio.m3u8", split, count, plan.value("audioFragmented", false));
                lists[resource] = "#EXTM3U\n#EXT-X-VERSION:7\n"
                                  "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"audio\",DEFAULT=YES,"
                                  "AUTOSELECT=YES,URI=\"audio.m3u8\"\n"
                                  "#EXT-X-STREAM-INF:BANDWIDTH=8000000,AUDIO=\"a\"\nvideo.m3u8\n";
            }
        }
        listener.fd = socket(AF_INET, SOCK_STREAM, 0);
        sockaddr_in endpoint{};
        endpoint.sin_family = AF_INET;
        endpoint.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
        socklen_t size = sizeof(endpoint);
        require(listener.fd >= 0 && bind(listener.fd, reinterpret_cast<sockaddr *>(&endpoint), size) == 0 &&
                    getsockname(listener.fd, reinterpret_cast<sockaddr *>(&endpoint), &size) == 0 &&
                    listen(listener.fd, 16) == 0 && fcntl(listener.fd, F_SETFL, O_NONBLOCK) == 0,
                "Unable to start playback cache", "preview_start_failed");
        for (int i = 0; i < 5; ++i)
            workers.emplace_back([this] { serve(); });
        return "http://127.0.0.1:" + std::to_string(ntohs(endpoint.sin_port)) + route + resource;
    }

    // One producer. A request for an uncached piece takes precedence over
    // prefetch, including a seek to the tail of an MP4 for its index.
    J advance(int done) {
        require(done == outstanding, "Unexpected segment order");
        if (done >= 0) {
            require(size_t(done) < ready.size(), "Invalid download segment");
            if (length) {
                int64_t start = int64_t(done) * block;
                int n = int(std::min<int64_t>(block, length - start));
                std::vector<char> bytes(n);
                std::ifstream file(base + ".block", std::ios::binary);
                require(file.read(bytes.data(), n) && file.peek() == EOF &&
                            pwrite(direct.fd, bytes.data(), n, start) == n,
                        "Cache write failed");
                cached += n;
            } else if (!str(plan["parts"][done], "key").empty()) {
                std::ifstream k(segment(done) + ".key", std::ios::binary);
                keys[done].resize(16);
                require(k.read(keys[done].data(), 16) && k.peek() == EOF, "Invalid segment key");
            }
        }
        std::lock_guard guard(lock);
        if (done >= 0) {
            ready[done] = true;
            changed.notify_all();
        }
        while (cursor < ready.size() && ready[cursor])
            ++cursor;
        int index = cursor < ready.size() ? int(cursor) : -1;
        while (!demand.empty()) {
            int i = demand.back();
            demand.pop_back();
            if (!ready[i]) {
                index = i;
                break;
            }
        }
        outstanding = index;
        return {{"index", index}, {"count", ready.size()}, {"cached", cached}};
    }
    bool waitFor(int index) {
        std::unique_lock guard(lock);
        if (ready[index])
            return true;
        if (std::find(demand.begin(), demand.end(), index) == demand.end())
            demand.push_back(index);
        changed.wait_for(guard, std::chrono::seconds(45), [&] { return stopped || ready[index]; });
        return !stopped && ready[index];
    }
    void serve() {
        while (!stopped) {
            pollfd p{listener.fd, POLLIN, 0};
            if (poll(&p, 1, 150) <= 0)
                continue;
            Socket client{accept(listener.fd, nullptr, nullptr)};
            if (client.fd < 0)
                continue;
            fcntl(client.fd, F_SETFL, 0);
#ifdef SO_NOSIGPIPE
            int yes = 1;
            setsockopt(client.fd, SOL_SOCKET, SO_NOSIGPIPE, &yes, sizeof(yes));
#endif
            timeval timeout{4, 0};
            setsockopt(client.fd, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
            setsockopt(client.fd, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
            try {
                respond(client);
            } catch (...) {
                static constexpr char error[] =
                    "HTTP/1.1 404 Not Found\r\nConnection: close\r\nContent-Length: 0\r\n\r\n";
                client.sendAll(error, sizeof(error) - 1);
            }
        }
    }
    void respond(Socket &client) {
        string request;
        while (request.find("\r\n\r\n") == string::npos) {
            char buf[2048];
            auto n = recv(client.fd, buf, sizeof(buf), 0);
            require(n > 0 && request.size() < 16384, "request");
            request.append(buf, n);
        }
        std::istringstream lines(request);
        string method, path, protocol;
        lines >> method >> path >> protocol;
        lines.ignore(16384, '\n');
        require((method == "GET" || method == "HEAD") && path.rfind(route, 0) == 0, "route");
        path.erase(0, route.size());
        string body, type;
        auto list = lists.find(path);
        if (list != lists.end()) {
            body = list->second;
            type = "application/vnd.apple.mpegurl";
        } else if (length) {
            require(path.rfind("video.", 0) == 0, "resource");
            type = fileType;
        } else {
            require(path.size() > 3 && path[0] == 'p', "segment");
            size_t used = 0;
            int i = std::stoi(path.substr(1), &used);
            require(i >= 0 && size_t(i) < ready.size() && path.at(used + 1) == '.' && waitFor(i), "segment");
            auto bytes = hls_bytes(segment(i), static_cast<const J &>(plan).at("parts").at(i), keys[i]);
            body.assign(reinterpret_cast<const char *>(bytes.data()), bytes.size());
            type = path.substr(used + 1) == ".ts" ? "video/mp2t" : "video/mp4";
        }
        int64_t size = length ? length : int64_t(body.size()), from = 0, to = size - 1;
        string line;
        bool range = false;
        while (std::getline(lines, line)) {
            if (line == "\r")
                break;
            if (strncasecmp(line.c_str(), "Range: bytes=", 13) != 0)
                continue;
            auto dash = line.find('-', 13);
            require(dash != string::npos, "range");
            if (dash == 13) {
                auto suffix = std::stoll(line.substr(14));
                require(suffix > 0, "range");
                from = std::max<int64_t>(0, size - suffix);
            } else {
                from = std::stoll(line.substr(13, dash - 13));
                if (dash + 1 < line.size() && std::isdigit(static_cast<unsigned char>(line[dash + 1])))
                    to = std::min<int64_t>(to, std::stoll(line.substr(dash + 1)));
            }
            range = true;
        }
        if (from < 0 || from > to) {
            string res = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" +
                         std::to_string(size) + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
            client.sendAll(res.data(), res.size());
            return;
        }
        string head = range ? "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes " + std::to_string(from) +
                                  "-" + std::to_string(to) + "/" + std::to_string(size) + "\r\n"
                            : "HTTP/1.1 200 OK\r\n";
        head +=
            "Connection: close\r\nCache-Control: no-store\r\nAccept-Ranges: bytes\r\nContent-Type: " + type +
            "\r\nContent-Length: " + std::to_string(to - from + 1) + "\r\n\r\n";
        if (!client.sendAll(head.data(), head.size()) || method == "HEAD")
            return;
        if (!length) {
            client.sendAll(body.data() + from, to - from + 1);
            return;
        }
        std::vector<char> buf(65536);
        while (!stopped && from <= to) {
            if (!waitFor(int(from / block)))
                return;
            size_t n = std::min<int64_t>({int64_t(buf.size()), to - from + 1, block - (from % block)});
            if (pread(direct.fd, buf.data(), n, from) != ssize_t(n) || !client.sendAll(buf.data(), n))
                return;
            from += n;
        }
    }
};

std::mutex sessionLock;
std::unique_ptr<Preview> active;
} // namespace

J preview(const string &root, const J &q) {
    std::lock_guard guard(sessionLock);
    if (q["op"] == "previewOpen") {
        require(!active, "Finish the previous download and playback first.");
        auto session = std::make_unique<Preview>();
        auto url = session->start(root, q);
        active = std::move(session);
        return {{"url", url}};
    }
    if (!active || active->token != str(q, "token")) {
        require(q["op"] == "previewClose", "Playback cache closed");
        return J::object();
    }
    if (q["op"] == "previewClose") {
        active->checkpoint();
        active.reset();
        return J::object();
    }
    return active->advance(q.value("done", -1));
}
} // namespace kt

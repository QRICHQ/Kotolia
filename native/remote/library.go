package main

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"path"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"
)

var mediaID = regexp.MustCompile("^[a-zA-Z0-9_-]{1,256}$")

type login struct {
	User        struct{ ID string }
	AccessToken string
	until       time.Time
}

var logins = map[string]login{}
var loginLock sync.Mutex

func (a api) authenticate(ctx context.Context) (string, error) {
	s := a.server
	auth := fmt.Sprintf(`MediaBrowser Client="Kotolia", Device="Kotolia", DeviceId="%s", Version="1.0"`, s.ID)
	a.headers.Set("Authorization", auth)
	a.headers.Set("X-Emby-Authorization", auth)
	key := revision(s.ID + "\x00" + s.Address + "\x00" + s.User + "\x00" + s.Secret)
	loginLock.Lock()
	defer loginLock.Unlock()
	data, ok := logins[key]
	if !ok || time.Now().After(data.until) {
		payload, _ := json.Marshal(map[string]string{"Username": s.User, "Pw": s.Secret})
		if err := a.decode(ctx, "POST", a.link("Users/AuthenticateByName"), string(payload), http.Header{"Content-Type": {"application/json"}}, &data); err != nil {
			return "", err
		}
		if !mediaID.MatchString(data.User.ID) || data.AccessToken == "" || strings.ContainsAny(data.AccessToken, "\"\r\n") {
			return "", denied
		}
		if len(logins) > 16 {
			clear(logins)
		}
		data.until = time.Now().Add(15 * time.Minute)
		logins[key] = data
	}
	a.headers.Set("Authorization", auth+`, Token="`+data.AccessToken+`"`)
	a.headers.Set("X-Emby-Token", data.AccessToken)
	return data.User.ID, nil
}
func description(year int, duration int64, series string, season, number int) string {
	var fields []string
	if series != "" {
		fields = append(fields, series)
	}
	if number > 0 {
		fields = append(fields, fmt.Sprintf("S%02d E%02d", season, number))
	}
	if year > 0 {
		fields = append(fields, strconv.Itoa(year))
	}
	if duration >= 60000 {
		fields = append(fields, fmt.Sprintf("%d:%02d", duration/3600000, duration/60000%60))
	}
	return strings.Join(fields, "  ·  ")
}
func (a api) library(ctx context.Context, q request) (reply, *reader, error) {
	if q.ID != "" && !mediaID.MatchString(q.ID) {
		return nil, nil, invalid
	}
	user, err := a.authenticate(ctx)
	if err != nil {
		return nil, nil, err
	}
	if q.Op == "open" {
		u := a.link("Videos/" + q.ID + "/stream")
		u.RawQuery = "static=true"
		return a.stream(ctx, u)
	}
	u := a.link("Users/" + user + "/Views")
	if q.ID != "" {
		u = a.link("Users/" + user + "/Items")
		p := url.Values{"ParentId": {q.ID}, "StartIndex": {strconv.Itoa(q.Start)}, "Limit": {"80"}, "Fields": {"MediaSources,Overview"}, "SortBy": {"SortName"}}
		u.RawQuery = p.Encode()
	}
	var result struct {
		TotalRecordCount int
		Items            []struct {
			ID, Name, Type, MediaType, Container, SeriesName, Overview string
			IsFolder                                                   bool
			ProductionYear, ParentIndexNumber, IndexNumber             int
			RunTimeTicks                                               int64
			ImageTags                                                  map[string]string
			MediaSources                                               []struct{ Container string }
		}
	}
	if err := a.decode(ctx, "GET", u, "", nil, &result); err != nil {
		return nil, nil, err
	}
	items := []entry{}
	for _, v := range result.Items {
		if !mediaID.MatchString(v.ID) {
			continue
		}
		item := entry{ID: v.ID, Title: v.Name, Overview: v.Overview, Folder: v.IsFolder || q.ID == "", Detail: description(v.ProductionYear, v.RunTimeTicks/10000, v.SeriesName, v.ParentIndexNumber, v.IndexNumber)}
		if v.ImageTags["Primary"] != "" {
			item.Poster = v.ID
		}
		if !item.Folder {
			if v.MediaType != "Video" && v.Type != "Movie" && v.Type != "Episode" && v.Type != "Video" {
				continue
			}
			container := v.Container
			if len(v.MediaSources) > 0 {
				container = v.MediaSources[0].Container
			}
			ext := extension("file." + container)
			if ext == "" {
				ext = ".mp4"
			}
			item.Source = source(q.Server, v.ID, "", ext)
		}
		items = append(items, item)
	}
	next := q.Start + len(result.Items)
	return reply{"items": items, "next": next, "more": q.ID != "" && len(result.Items) > 0 && result.TotalRecordCount > next}, nil, nil
}

type plexItem struct {
	RatingKey string `xml:"ratingKey,attr"`
	Key       string `xml:"key,attr"`
	Title     string `xml:"title,attr"`
	Summary   string `xml:"summary,attr"`
	Thumb     string `xml:"thumb,attr"`
	Year      int    `xml:"year,attr"`
	Duration  int64  `xml:"duration,attr"`
	Type      string `xml:"type,attr"`
	Index     int    `xml:"index,attr"`
	Season    int    `xml:"parentIndex,attr"`
	Series    string `xml:"grandparentTitle,attr"`
	Media     []struct {
		Container string `xml:"container,attr"`
		Part      []struct {
			Key string `xml:"key,attr"`
		} `xml:"Part"`
	} `xml:"Media"`
}
type plexList struct {
	Folders []plexItem `xml:"Directory"`
	Videos  []plexItem `xml:"Video"`
	Total   int        `xml:"totalSize,attr"`
}

func (a api) plexHeaders() {
	a.headers.Set("X-Plex-Token", a.server.Secret)
	a.headers.Set("X-Plex-Client-Identifier", a.server.ID)
	a.headers.Set("X-Plex-Product", "Kotolia")
	a.headers.Set("Accept", "application/xml")
}
func (a api) plex(ctx context.Context, q request) (reply, *reader, error) {
	a.plexHeaders()
	if q.Op == "open" {
		if !strings.HasPrefix(q.ID, "/library/parts/") || !safePath(strings.TrimPrefix(q.ID, "/")) {
			return nil, nil, invalid
		}
		return a.stream(ctx, a.link(q.ID))
	}
	route := "library/sections"
	if q.ID != "" {
		typ, id, ok := strings.Cut(q.ID, ":")
		if !ok || !mediaID.MatchString(id) {
			return nil, nil, invalid
		}
		switch typ {
		case "section":
			route += "/" + id + "/all"
		case "item":
			route = "library/metadata/" + id + "/children"
		default:
			return nil, nil, invalid
		}
	}
	a.headers.Set("X-Plex-Container-Start", strconv.Itoa(q.Start))
	a.headers.Set("X-Plex-Container-Size", "80")
	var result plexList
	if err := a.decode(ctx, "GET", a.link(route), "", nil, &result); err != nil {
		return nil, nil, err
	}
	items := []entry{}
	for _, d := range result.Folders {
		id := "item:" + d.RatingKey
		if q.ID == "" {
			if d.Type != "movie" && d.Type != "show" && d.Type != "video" {
				continue
			}
			id = "section:" + d.Key
		}
		items = append(items, entry{Title: d.Title, ID: id, Folder: true, Poster: d.Thumb, Detail: description(d.Year, 0, "", 0, 0)})
	}
	for _, v := range result.Videos {
		if len(v.Media) == 0 || len(v.Media[0].Part) == 0 {
			continue
		}
		id := strings.Split(v.Media[0].Part[0].Key, "?")[0]
		if !strings.HasPrefix(id, "/library/parts/") {
			continue
		}
		ext := extension(id)
		if ext == "" {
			ext = extension("file." + v.Media[0].Container)
		}
		if ext == "" {
			ext = ".mp4"
		}
		number := 0
		if v.Type == "episode" {
			number = v.Index
		}
		items = append(items, entry{Title: v.Title, ID: id, Overview: v.Summary, Poster: v.Thumb, Source: source(q.Server, id, "", ext), Detail: description(v.Year, v.Duration, v.Series, v.Season, number)})
	}
	next := q.Start + len(result.Folders) + len(result.Videos)
	return reply{"items": items, "next": next, "more": next > q.Start && result.Total > next}, nil, nil
}

// Shelves need thumbnails. A title that fills the screen asks for a large picture.
func poster(ctx context.Context, s server, id string, large bool, buf []byte) (reply, error) {
	width, height := 360, 540
	if large {
		width, height = 1080, 1620
	}
	a, err := endpoint(s)
	if err != nil {
		return nil, err
	}
	var u *url.URL
	switch s.Kind {
	case "jellyfin", "emby":
		if !mediaID.MatchString(id) {
			return nil, invalid
		}
		if _, e := a.authenticate(ctx); e != nil {
			return nil, e
		}
		u = a.link("Items/" + id + "/Images/Primary")
		u.RawQuery = "quality=80&maxWidth=" + strconv.Itoa(width)
	case "plex":
		if !strings.HasPrefix(id, "/library/metadata/") || path.Clean(id) != id || strings.ContainsAny(id, "?#") {
			return nil, invalid
		}
		a.plexHeaders()
		u = a.link("photo/:/transcode")
		u.RawQuery = url.Values{"url": {id}, "width": {strconv.Itoa(width)}, "height": {strconv.Itoa(height)}, "minSize": {"1"}}.Encode()
	default:
		return nil, invalid
	}
	res, e := a.call(ctx, "GET", u, "", nil)
	if e != nil {
		return nil, e
	}
	defer res.Body.Close()
	if !strings.HasPrefix(res.Header.Get("Content-Type"), "image/") || res.ContentLength > int64(len(buf)) {
		return nil, unsupported
	}
	n, e := io.ReadFull(res.Body, buf)
	if e != nil && e != io.ErrUnexpectedEOF {
		return nil, e
	}
	return reply{"count": n}, nil
}

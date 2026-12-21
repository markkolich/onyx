# onyx

Onyx is a simple web-interface for AWS S3. Internally, it stores files in AWS S3 and searchable object metadata in AWS DynamoDB.

It's built for Java 25, deploys from a single (fat/uber) JAR file, and runs beautifully on any box big or small.

With Onyx, the browser uploads files to AWS S3 &mdash; Onyx generates a pre-signed upload URL that allows authenticated users to `PUT` files directly to S3 within the browser. Similarly, file downloads are downloaded from AWS S3 &mdash; Onyx generates a pre-signed download URL that allows users to `GET` visible files directly from S3. Effectively, this means that file uploads and downloads are handled directly by AWS, not the web-server/host that runs Onyx.

This is advantageous for a number of reasons:

1. Bandwidth constraints: the web-server/host that is running Onyx doesn't process uploads or downloads, so you don't have to worry about a thundering-herd completely saturating your network. These file transfers are handled by AWS S3.
1. S3 bucket privacy: the S3 bucket in which Onyx stores binary objects (files) remains completely private, so users can only download files from S3 if Onyx allows them. Further, the download URLs are time-bombed, so every pre-signed download URL expires after some configurable amount of time. And, all files are encrypted at rest (as configured in the AWS Management Console).
1. Keep metadata in the cloud: Onyx relies on DynamoDB to store and manage all metadata about the files and directories for a given user. As a result, there are no local databases to run or manage.

## What it looks like

https://onyx.koli.ch

<img src="docs/onyx-0.1-home.png">

<img src="docs/onyx-0.1-browse.png">

<img src="docs/onyx-0.1-upload.png">

<img src="docs/onyx-0.1-create-directory.png">

## Why?

Like many of us, I accumulated literally thousands of documents/files over decades of "life". Tax documents, financial records, medical records, manuals, code snippets, text pads, and family photos & videos we're sitting in several places spread over multiple personal devices: server, laptop, phone, etc. These life-critical documents and files I had accumulated were sitting in a poorly organized set of directories/folders on multiple devices.

I've been meaning to do something about this problem, and so I woke up one day and decided to consolidate my digital life.

To that end, I needed a platform that:

1. solves the "backup problem"
1. allows me to bring my own encryption keys for data at rest
1. enables me to publicly share specific files and directories
1. runs on a tiny [Raspberry Pi](https://www.raspberrypi.org/products/raspberry-pi-4-model-b/) in my data closet at home

As such, I sat down and built Onyx.

Oh sure, I could just have sucked it up and used any of the popular "cloud content management and file sharing services" already out there instead of rolling my own, but where's the fun in that!?

### The backup problem

Most of my life-critical files were sitting on a beefy 6TB RAID volume within an HP Proliant ML350 G5 server in my home office. I was fed up with administering this machine: the fan noise, the failed disks, the monthly electricity cost, etc. I just wanted to get rid of it and move the important content on it to "the cloud".

Not only is this net cheaper in the long run, but I now can now rely on AWS S3 (using my own encryption keys) to manage the redundant copies (backups) of these important files for me securely off-site.

### The trust problem

I wanted to build something I control end-to-end: something that I can trust. Meaning, a platform on which can manage the encryption keys used to encrypt files at rest in "the cloud" at AWS.

### The sharing problem

While much of my content is strictly private, there are a handful of files and directories I wanted to make public &mdash; this is content I want to publicly share with family, friends, and the internet at large.

As a result, Onyx has built-in support for private and public (sharable) files and directories. Once uploaded, users can mark a file or directory public, allowing others to see these resources while browsing Onyx. By comparision, any private file or directory remains hidden and is only visible to the resource owner with authentication.

### The hardware problem

I downsized and transitioned the web-sites and services I cared out to a fanless, solid-state Raspberry Pi. A tiny [RP4 Model B](https://www.raspberrypi.org/products/raspberry-pi-4-model-b/) completely replaced the noisy and expensive HP Proliant in my home office, and I was finally able to `shred` and `poweroff` the Proliant for good after uploading my content to Onyx.

## Bootstrap

This project is built and managed using Apache Maven.

To clone, build, and run this project you must have <a href="https://maven.apache.org">Maven installed and configured</a>.

To begin, clone the repository.

    #~> git clone https://github.com/markkolich/onyx.git

Run `mvn package` from within your newly cloned *onyx* directory to complete your first build build:

    #~> cd onyx
    #~/onyx> mvn package

The resulting runnable fat/uber JAR will be placed into the local *dist* directory.

### AWS resources

Onyx needs a DynamoDB table and an S3 bucket, and does not create either. Both have to exist before it is started: at startup it looks up the home directory of every configured user in the table, and creates the ones that are missing.

The commands below use the [AWS CLI](https://aws.amazon.com/cli/), a table named `onyx`, a bucket named `my-onyx-bucket` and the `us-west-1` region. Change those to your own, and use the same names and regions in your config.

#### The table

One item per file or directory, keyed by its `path` and its `parent` directory. Two indexes serve the listings: `parent-index` finds what is in a directory, and `favorite-index` finds a user's favorites. Onyx looks the indexes up by those names, so they have to be exactly that.

```
aws dynamodb create-table \
  --region us-west-1 \
  --table-name onyx \
  --billing-mode PAY_PER_REQUEST \
  --deletion-protection-enabled \
  --attribute-definitions \
      AttributeName=path,AttributeType=S \
      AttributeName=parent,AttributeType=S \
      AttributeName=favoriteOwner,AttributeType=S \
  --key-schema \
      AttributeName=path,KeyType=HASH \
      AttributeName=parent,KeyType=RANGE \
  --global-secondary-indexes \
      'IndexName=parent-index,KeySchema=[{AttributeName=parent,KeyType=HASH}],Projection={ProjectionType=ALL}' \
      'IndexName=favorite-index,KeySchema=[{AttributeName=favoriteOwner,KeyType=HASH},{AttributeName=path,KeyType=RANGE}],Projection={ProjectionType=ALL}'

aws dynamodb wait table-exists --region us-west-1 --table-name onyx
```

`PAY_PER_REQUEST` bills for each read and write, with no capacity to plan. A table with provisioned capacity works just as well: replace that line with `--billing-mode PROVISIONED --provisioned-throughput ReadCapacityUnits=5,WriteCapacityUnits=5`, and add `,ProvisionedThroughput={ReadCapacityUnits=5,WriteCapacityUnits=5}` to each of the two indexes.

#### The bucket

```
aws s3api create-bucket \
  --region us-west-1 \
  --bucket my-onyx-bucket \
  --create-bucket-configuration LocationConstraint=us-west-1
```

In `us-east-1`, and only there, leave the `--create-bucket-configuration` line out.

The bucket stays private. Nothing in it is ever served publicly, even a file that Onyx shows as public: every download goes through a pre-signed URL.

```
aws s3api put-public-access-block \
  --region us-west-1 \
  --bucket my-onyx-bucket \
  --public-access-block-configuration \
      BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
```

The browser uploads straight to the bucket, so the bucket has to allow a `PUT` from wherever Onyx is served. List every address users reach Onyx at, exactly as it appears in the browser:

```
aws s3api put-bucket-cors \
  --region us-west-1 \
  --bucket my-onyx-bucket \
  --cors-configuration '{
    "CORSRules": [
      {
        "AllowedOrigins": ["http://localhost:8080", "https://onyx.example.com"],
        "AllowedMethods": ["PUT"],
        "AllowedHeaders": ["*"]
      }
    ]
  }'
```

Versioning is optional. With it, a deleted file can be recovered from the bucket until it is deleted permanently; without it, every delete is final.

```
aws s3api put-bucket-versioning \
  --region us-west-1 \
  --bucket my-onyx-bucket \
  --versioning-configuration Status=Enabled
```

Set `s3.versioning-enabled` in your config to match.

A versioned bucket keeps every version of every object it has ever held, and bills for all of them. This rule, also optional, removes the versions that have been replaced, 14 days after they were, while always keeping the most recent of them, which for a deleted file is the file itself:

```
aws s3api put-bucket-lifecycle-configuration \
  --region us-west-1 \
  --bucket my-onyx-bucket \
  --lifecycle-configuration '{
    "Rules": [
      {
        "ID": "expire-replaced-versions",
        "Status": "Enabled",
        "Filter": {},
        "NoncurrentVersionExpiration": {
          "NoncurrentDays": 14,
          "NewerNoncurrentVersions": 1
        }
      }
    ]
  }'
```

#### Permissions

The access key in your config has to be allowed to do the following:

| Service | Actions | On |
|---|---|---|
| DynamoDB | `Query`, `PutItem`, `DeleteItem`, `BatchWriteItem` | the table and its two indexes |
| DynamoDB | `CreateBackup`, `ListBackups`, `DescribeBackup`, `DeleteBackup` | only if the Backup job is on |
| S3 | `ListBucket`, `ListBucketVersions` | the bucket |
| S3 | `GetObject`, `PutObject`, `DeleteObject`, `DeleteObjectVersion`, `AbortMultipartUpload` | every object in the bucket |
| SNS | `Publish` | only if `two-factor-auth` is on |

### Configuration

Onyx is configured with HOCON using [lightbend/config](https://github.com/lightbend/config).

Every setting that is the same for most installations has a default, in [application.conf](src/main/resources/application.conf), which is also where each one is described. What is left is what belongs to your installation, and has to be set in a config file of your own.

In development, create a `~/.config/onyx/onyx-dev.conf` file with the following contents:

```hocon
include "application"

onyx {
  security {
    // See "Generating Signer Keys" below.
    signer-public-key = "[URL-SAFE BASE64 ENCODED PUBLIC KEY]"
    signer-private-key = "[URL-SAFE BASE64 ENCODED PRIVATE KEY]"
  }

  session {
    users = [
      {
        username = "[YOUR ONYX USERNAME HERE]"
        password = "$2a$12$.1VBtRRW.wKgE1iUoArKfuzHOyLTGe.7u6qmvV7bnSlXbvXDdPhga" // dev
        // Only used to send a login code by SMS, when two-factor-auth is enabled.
        mobileNumber = "+15555550100"
      }
    ]
  }

  aws {
    access-key = "[YOUR AWS ACCESS KEY HERE]"
    secret-key = "[YOUR AWS SECRET KEY HERE]"

    dynamo-db {
      region = "us-west-1"
      table-name = "[YOUR DYNAMO DB TABLE NAME HERE]"
    }

    s3 {
      region = "us-west-1"
      bucket-name = "[YOUR S3 BUCKET NAME HERE]"

      // Whether versioning is turned on for the bucket. This has to match the bucket: it
      // decides how Onyx deletes an object.
      versioning-enabled = false
    }

    // Only used to send a login code by SMS, when two-factor-auth is enabled.
    sns {
      region = "us-west-1"
    }
  }

  search {
    solr {
      // The solr/config directory of this repository, or a copy of it.
      config-dir = "/path/to/onyx/solr/config"
    }
  }
}
```

Out of the box that is an Onyx at `http://localhost:8080/onyx` with password login, the search index and the local cache under `~/.onyx`, and the Sizer and Indexer jobs running once a day. A real deployment will also want to set at least these, all described in `application.conf`:

* `base-uri`, `session.domain` and `session.https`, to match the address Onyx is served at.
* `session.webauthn-auth-enabled` with the `webauthn` block, for passkeys, and `two-factor-auth.enabled`, for a login code by SMS.
* `local-cache.enabled`, to serve favorite files from local disk.
* `reaper.run-on-schedule` and `backup.run-on-schedule`. Both jobs are off by default: the Reaper deletes S3 objects that have no record in DynamoDB, and the Backup job's DynamoDB backups are billed.
* `filter.upload.filter`, to refuse uploads of files such as `**/.DS_Store`.

### Generating Signer Keys

Onyx uses a public-private RSA key pair to digitally sign and verify cookies. The keys must be in DER format, encoded as URL-safe Base64 strings. The public key uses X.509 encoding and the private key uses PKCS#8 encoding.

To generate a 4096-bit RSA key pair:

```bash
# Generate a 4096-bit RSA private key in PEM format
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out private.pem

# Export the public key as URL-safe Base64 (X.509 DER)
openssl rsa -in private.pem -pubout -outform DER | base64 | tr -d '\n' | tr '+/' '-_'

# Export the private key as URL-safe Base64 (PKCS#8 DER)
openssl pkcs8 -topk8 -nocrypt -in private.pem -outform DER | base64 | tr -d '\n' | tr '+/' '-_'
```

Place the resulting values in your configuration file within the `security` block:

```hocon
onyx {
  security {
    signer-key-algorithm = "RSA"
    signer-public-key = "<URL-safe Base64 encoded public key>"
    signer-private-key = "<URL-safe Base64 encoded private key>"
  }
}
```

When running Onyx locally, specify your configuration file by passing a `-Dconfig.file` system property on the command line:

```
java -Dconfig.file=/path/to/your/onyx.conf -jar dist/onyx-0.1-runnable.jar
```

## API

Everything the web interface does goes through a JSON API under `/api/v1`, and anything else can use it too.

The API never carries file content. An upload or a download is two steps: ask Onyx, which answers with a pre-signed S3 URL, then send or fetch the bytes directly to or from S3 with that URL. Pre-signed URLs stop working after `s3.asset-url-validity-duration`.

### Authentication

A request is authenticated in one of two ways:

* An API key, sent as `Authorization: Onyx <api-key>`.
* The `_onyx` session cookie that the web interface sets at login.

The scheme is the exact string `Onyx` followed by one space, and it is case-sensitive. A header in any other scheme, or a key sent with no scheme at all, is ignored: the request is then treated as if it carried no key. A key that is malformed, or that has been deleted, is treated the same way.

`GET /api/v1/me` is the way to check a credential. It changes nothing, and answers `401` unless the request is authenticated:

```
curl -H "Authorization: Onyx $ONYX_API_KEY" https://onyx.example.com/api/v1/me
```

```
{"username": "foobar", "type": "API", "expiry": "..."}
```

`type` is `API` for an API key and `USER` for a session cookie.

API keys are created, listed and deleted with the API itself:

| Method | Route | Body | Answers |
|---|---|---|---|
| `POST` | `/apikey` | `{description}` | `201` `{apiKey, keyHash, description, createdAt}` |
| `GET` | `/apikey` | | `{keys: [{keyHash, description, createdAt}]}` |
| `DELETE` | `/apikey/{keyHash}` | | `204`, or `404` if there is no such key |

The key itself, `apiKey`, is in the answer to the `POST` and nowhere else, ever: Onyx keeps only its hash. `keyHash` is what identifies a key afterwards.

### Paths and permissions

Every resource route ends in `/{username}/{path}`, where `path` is the file or directory's path inside that user's home directory. Percent-encode each part of the path, but leave the slashes between parts as they are.

What a request may do depends on who is asking and on the resource's visibility:

| | Public resource | Private resource |
|---|---|---|
| Read, not authenticated | allowed | `404` |
| Read, authenticated as someone else | allowed | `403` |
| Read, authenticated as the owner | allowed | allowed |
| Write, not authenticated | `401` | `401` |
| Write, authenticated as someone else | `403` | `403` |

A private resource answers `404` to a request that is not authenticated, the same as a path with nothing at it, so that the answer does not say whether anything is there.

### Resources

A file or a directory is described the same way wherever it appears:

```
{
  "path": "/foobar/documents/baz.txt",
  "parent": "/foobar/documents",
  "name": "baz.txt",
  "metadata": {
    "type": "FILE",
    "visibility": "PRIVATE",
    "owner": "foobar",
    "createdAt": "2026-01-01T00:00:00Z",
    "lastAccessedAt": "2026-01-02T00:00:00Z",
    "description": "",
    "size": 12345,
    "sizeReadable": "12.1 KiB",
    "favorite": false
  }
}
```

`type` is `FILE` or `DIRECTORY`, and `visibility` is `PUBLIC` or `PRIVATE`. A field with no value is left out rather than sent as `null`.

| Method | Route | Query | Body | Answers |
|---|---|---|---|---|
| `GET` | `/browse` | | | `{path, children}`: every user's home directory |
| `GET` | `/browse/{username}[/{path}]` | | | the directory, plus `children` |
| `GET` | `/favorites/{username}[/{path}]` | | | `{path, children}`: favorite files, owner only |
| `GET` | `/file/{username}/{path}` | | | the file |
| `GET` | `/directory/{username}[/{path}]` | | | the directory |
| `POST` | `/directory/{username}/{path}` | `recursive` | `{description, visibility}` | the new directory |
| `PUT` | `/file/{username}/{path}` | | `{description, visibility, favorite}` | the file, updated |
| `PUT` | `/directory/{username}[/{path}]` | | `{description, visibility, favorite}` | the directory, updated |
| `DELETE` | `/file/{username}/{path}` | `permanent` | | the file that was deleted |
| `DELETE` | `/directory/{username}/{path}` | `permanent` | | the directory that was deleted |

* A directory listing shows a reader who is not its owner only the public resources in it.
* `PUT` changes only the fields that are in the body.
* `recursive=true` creates any parent directories that are missing. Without it, a missing parent is a `404`.
* Creating something where something already exists is a `409`.
* Deleting a directory deletes everything in it.
* A favorite cannot be deleted (`400`). Remove the favorite first.
* A delete removes the resource from Onyx at once. What becomes of the S3 object behind it depends on the bucket. In a bucket without versioning the object is gone, and `permanent` makes no difference. In a versioned bucket (`s3.versioning-enabled = true`) the object stays recoverable behind a delete marker, unless the delete is sent with `permanent=true`, which removes every version of it and cannot be undone.

### Uploading

```
POST /api/v1/file/{username}/{path}?recursive=true
{"size": 12345, "description": "", "visibility": "PRIVATE"}
```

answers `201` with `{"presignedUploadUrl": "..."}`, and the same URL in the `Location` header. `PUT` the file's bytes to that URL to finish the upload.

* `size` is the file's size in bytes. Onyx records what it is told and does not measure the object.
* The file exists, as far as Onyx is concerned, as soon as the `POST` answers, whether or not the bytes ever arrive.
* If something is already at the path the answer is `409`, unless `overwrite=true`, which replaces it and keeps its description if the request gives none.
* A file larger than `s3.max-upload-file-size` is refused with `412`, and a file name that matches the configured upload filter with `422`.

A larger file goes up in parts:

| Method | Route | Query | Body | Answers |
|---|---|---|---|---|
| `POST` | `/file-multipart/{username}/{path}` | `recursive`, `overwrite` | as for an upload | `201` `{uploadId, partSize, parts: [{partNumber, presignedUrl}]}` |
| `PUT` | `/file-multipart/{username}/{path}` | `uploadId` | `{parts: [{partNumber, eTag}]}` | the file |
| `DELETE` | `/file-multipart/{username}/{path}` | `uploadId` | | `204` |

`PUT` each part of `partSize` bytes (the last may be shorter) to its `presignedUrl`, keep the `ETag` header S3 answers each with, then complete the upload with the list of them. The `DELETE` abandons an upload and removes the file. The limits are `s3.multipart-upload-max-file-size` and 10,000 parts; past either the answer is `412`.

### Downloading

`GET /api/v1/download/{username}/{path}` answers with a redirect, whose `Location` is where the bytes are: a pre-signed S3 URL, or for a favorite file held in the local cache, a URL served by Onyx itself. `nocache=true` skips the cache.

Take the URL from the redirect, then fetch it without the `Authorization` header, which S3 would refuse alongside a pre-signed URL:

```
URL=$(curl -s -o /dev/null -w '%{redirect_url}' -H "Authorization: Onyx $ONYX_API_KEY" \
  https://onyx.example.com/api/v1/download/foobar/documents/baz.txt)
curl -f -o baz.txt "$URL"
```

A download that goes to S3 records the time as the file's `lastAccessedAt`. `GET /file/...` does not, so use that, not a download, to ask whether a file exists.

### Metadata

Other objects can be attached to a file, each under a key: a set of thumbnails under `thumbnails/1.jpg`, `thumbnails/2.jpg`, for example. They follow the file: readable by whoever can read it, writable by its owner, and deleted, permanently, when it is.

| Method | Route | Query | Answers |
|---|---|---|---|
| `GET` | `/metadata/{username}/{path}` | `type` | `{items: [{key}]}`, oldest first |
| `GET` | `/metadata-download/{username}/{path}` | `key` | a redirect to a pre-signed download URL |
| `PUT` | `/metadata/{username}/{path}` | `key` | `201` `{key, presignedUploadUrl}` |
| `DELETE` | `/metadata/{username}/{path}` | `key` | `204` |

`type` is for listing only, and narrows the list to one group of keys (`type=thumbnails`); without it every key is listed. `key` names one object exactly, and the other three routes answer `400` without it.

### Short links

`POST /api/v1/shortlink/{username}[/{path}]` answers `201` with `{"shortLinkUrl": "..."}`, a short URL that redirects to the file or directory. Only the owner can make one, and only for a public resource (`400` otherwise). A short link stops working if its resource is later made private or deleted.

### Errors

An error is answered with the matching HTTP status and a body that says why:

```
{"statusCode": 404, "message": "Found no file resource at path: /foobar/documents/baz.txt"}
```

With `dev-mode = true` the body also carries a `stackTrace`.

| Status | Meaning |
|---|---|
| `400` | The request cannot be carried out as asked: a missing query parameter, a path that is not the kind of resource the route is for, a favorite that cannot be deleted |
| `401` | Not authenticated, for a request that has to be |
| `403` | Authenticated, but not as the owner |
| `404` | Nothing at that path, or something private that the request may not see |
| `409` | Something already exists at that path |
| `412` | The file is larger than is allowed |
| `422` | The file name is one the upload filter refuses |
| `503` | A short link could not be made |

The other routes under `/api/v1` (`avatar` and `webauthn`) serve the web interface's own pages and login, and are not described here.

## Notes

Find all delete markers in an S3 bucket:

```
aws s3api list-object-versions \
  --bucket "bucket-name" \
  --output=json \
  --query='{Objects: DeleteMarkers[].{Key:Key,VersionId:VersionId}}'
```

Find and delete all delete markers in an S3 bucket (restoring the last noncurrent object to current):

```
aws s3api delete-objects --bucket "bucket-name" --delete "$(aws s3api list-object-versions \
  --bucket "bucket-name" \
  --output=json \
  --query='{Objects: DeleteMarkers[].{Key:Key,VersionId:VersionId}}')"
```

## Licensing

Copyright (c) 2027 <a href="https://mark.koli.ch">Mark S. Kolich</a>.

All code in this project is freely available for use and redistribution under the <a href="https://opensource.org/license/mit">MIT License</a>.

See <a href="https://github.com/markkolich/onyx/blob/master/LICENSE">LICENSE</a> for details.
